import { expect, test } from '@playwright/test'
import { openAdminSection } from './helpers/navigation.js'

test('две вкладки обновляют сессию по очереди, судья подтверждает пенальти', async ({ page, context }) => {
  let active = 0
  let peak = 0
  let rotations = 0
  let result = null
  const role = { userId: 1, id: 1, name: 'Судья', roles: ['REFEREE'], teamScopes: [] }
  await context.addInitScript(() => {
    localStorage.setItem('football_stats_persistent_session', '1')
    localStorage.setItem('football_stats_competition_context_v1', JSON.stringify({ seasonId: '1', competitionId: '2' }))
  })
  await context.route('http://127.0.0.1:8080/api/**', async route => {
    const path = new URL(route.request().url()).pathname
    let json = []
    if (path === '/api/auth/refresh') {
      rotations++
      peak = Math.max(peak, ++active)
      await new Promise(resolve => setTimeout(resolve, 200))
      active--
      json = { ...role, token: 'test' }
    } else if (path === '/api/auth/me' || path === '/api/admin/access/me') json = role
    else if (path === '/api/seasons') json = [{ id: 1, name: 'Сезон', status: 'ACTIVE', playoffEnabled: true, playoffTeamCount: 2 }]
    else if (path.endsWith('/competitions')) json = [{ id: 2, seasonId: 1, type: 'CHAMPIONSHIP', name: 'Чемпионат' }]
    else if (path === '/api/seasons/1/playoff/ties/3/winner') {
      result = route.request().postDataJSON()
      json = {}
    } else if (path.endsWith('/overview')) {
      json = { standings: [], tours: [], teams: [], playoffBracket: { teamCount: 2, ties: [{
        id: 3, roundCode: 'FINAL', roundOrder: 1, slotOrder: 1, title: 'Финал', homeTeamName: 'Альфа',
        awayTeamName: 'Волна', aggregateHomeScore: 2, aggregateAwayScore: 2,
        status: result ? 'COMPLETED' : 'AWAITING_PENALTIES', ...result,
      }] } }
    } else if (path.includes('notifications')) json = { items: [], count: 0, totalPages: 0 }
    await route.fulfill({ json })
  })
  const other = await context.newPage()
  await Promise.all([page.goto('/'), other.goto('/')])
  for (const tab of [page, other]) await expect(tab.getByRole('button', { name: /Судья/ }).first()).toBeVisible()
  expect(rotations).toBe(2)
  expect(peak).toBe(1)
  if (page.viewportSize().width <= 1000) {
    await page.getByRole('group', { name: 'Раздел чемпионата' }).getByRole('button', { name: 'Таблица', exact: true }).click()
  }
  await page.getByRole('button', { name: /Плей-офф|Сетка/i }).first().click()
  const form = page.locator('.shootout')
  await form.getByLabel('Альфа').fill('4')
  await form.getByLabel('Волна').fill('4')
  await form.getByRole('button').click()
  await expect(form.getByRole('alert')).toBeVisible()
  await form.getByLabel('Альфа').fill('5')
  await form.getByRole('button').click()
  await page.getByRole('button', { name: 'Подтвердить результат' }).click()
  await expect(page.getByText('Пенальти 5:4').first()).toBeVisible()
  expect(result).toEqual({ homePenaltyScore: 5, awayPenaltyScore: 4 })
})

test('организатор назначает ответную игру после полного круга регулярки', async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('football_stats_persistent_session', '1'))
  let saved
  const leg = { id: 8, homeTeamId: 1, awayTeamId: 2, homeTeamName: 'Искра', awayTeamName: 'Волна', tourId: 4, protocolStatus: 'VERIFIED' }
  await page.route('http://127.0.0.1:8080/api/**', async route => {
    const path = new URL(route.request().url()).pathname
    let json = []
    if (path.startsWith('/api/auth/') || path === '/api/admin/access/me') {
      json = { token: 'test', userId: 1, name: 'Организатор', roles: ['SUPER_ADMIN'], teamScopes: [] }
    } else if (path === '/api/seasons') json = [{ id: 1, name: '2026', roundsCount: 1, playoffEnabled: true, playoffTeamCount: 4 }]
    else if (path.endsWith('/competitions')) json = [{ id: 1, name: 'Чемпионат', type: 'CHAMPIONSHIP' }]
    else if (path === '/api/teams') json = [{ id: 1, name: 'Искра' }, { id: 2, name: 'Волна' }, { id: 3, name: 'Рубин' }]
    else if (path === '/api/tours') json = [{ id: 3, name: 'Тур 1', stageType: 'REGULAR' }, { id: 4, name: '1/2 финала', stageType: 'PLAYOFF' }]
    else if (path === '/api/tours/matches') json = [{ ...leg, id: 1, tourId: 3 }, leg]
    else if (path === '/api/tours/4/matches') {
      if (route.request().method() === 'POST') saved = route.request().postDataJSON()
      json = saved ? [leg, { ...saved, id: 9 }] : [leg]
    } else if (path.endsWith('/overview')) json = { playoffBracket: { ties: [
      { ...leg, roundCode: 'SEMIFINAL', legCount: 2, matchIds: saved ? [8, 9] : [8] },
    ] } }
    await route.fulfill({ json })
  })
  await page.goto('/admin')
  await openAdminSection(page, 'tours', 'Туры и матчи')
  await page.locator('.tour-context-fields select').first().selectOption('1')
  await page.locator('select').filter({ has: page.locator('option[value="4"]') }).selectOption('4')
  await page.getByLabel('Команда хозяев').selectOption('2')
  const away = page.getByLabel('Команда гостей')
  await expect(away.locator('option')).toHaveText(['Выберите команду', 'Искра'])
  await away.selectOption('1')
  await page.locator('.tour-match-form input[type=datetime-local]').fill('2026-10-01T18:30')
  await page.locator('.tour-match-form button[type=submit]').click()
  await expect(page.getByText('В этом раунде нет свободных пар для назначения матча.')).toBeVisible()
  expect(saved).toMatchObject({ homeTeamId: 2, awayTeamId: 1 })
})
