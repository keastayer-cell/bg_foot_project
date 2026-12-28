import { expect, test } from '@playwright/test'
import { activeSeason, mockProductBackend, restoreSession, scheduledMatch, seasonOverview } from './helpers/product.js'
import { openLeagueNavigation, openSeasonContext } from './helpers/navigation.js'

const longTeam = 'Альфа Богородского муниципального округа'
const longPlayer = 'Константин Константинопольский-Александровский'

test.beforeEach(async ({ page }, testInfo) => {
  test.skip(!testInfo.project.metadata.mobile, 'Проверка предназначена для мобильных проектов')
  await page.emulateMedia({ reducedMotion: 'reduce' })
})

async function expectNoHorizontalOverflow(page) {
  await expect.poll(async () => page.evaluate(() => {
    const width = window.innerWidth
    const scroll = document.documentElement.scrollWidth
    return scroll <= width ? 'ok' : 'document ' + scroll + ' > viewport ' + width
  })).toBe('ok')
  const viewport = page.viewportSize()
  expect(await page.evaluate(() => window.innerWidth)).toBe(viewport.width)
}

async function expectInsideViewport(page, locator, { scroll = true } = {}) {
  await expect(locator).toBeVisible()
  if (scroll) await locator.scrollIntoViewIfNeeded()
  await expect.poll(async () => locator.evaluate(element => {
    const box = element.getBoundingClientRect()
    const tolerance = 1
    const inside = box.width > 0 && box.height > 0 &&
      box.left >= -tolerance && box.top >= -tolerance &&
      box.right <= window.innerWidth + tolerance &&
      box.bottom <= window.innerHeight + tolerance
    return inside ? 'inside' : JSON.stringify({
      element: element.className || element.tagName,
      left: box.left, top: box.top, right: box.right, bottom: box.bottom,
      viewportWidth: window.innerWidth, viewportHeight: window.innerHeight,
    })
  })).toBe('inside')
}

async function expectAction(page, locator) {
  await expectInsideViewport(page, locator)
  await expect.poll(async () => locator.evaluate(element => {
    const box = element.getBoundingClientRect()
    const hit = document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2)
    return Boolean(hit && (hit === element || element.contains(hit)))
  })).toBe(true)
}

async function expectOverlay(page, locator) {
  await expectInsideViewport(page, locator, { scroll: false })
  await expect.poll(() => locator.evaluate(element => element.scrollWidth - element.clientWidth)).toBeLessThanOrEqual(1)
  await expectNoHorizontalOverflow(page)
}

async function setupPublic(page, role = null) {
  if (role) await restoreSession(page, role)
  else await mockProductBackend(page)

  const match = structuredClone(scheduledMatch)
  match.playersOnField = 1
  match.homeLineup.players[0].isStarter = true
  match.homeLineup.availablePlayers = [
    { playerId: 203, playerName: longPlayer, isGoalkeeper: false },
    { playerId: 204, playerName: 'Дмитрий Соколов', isGoalkeeper: true },
  ]
  const overview = structuredClone(seasonOverview)
  overview.teams[0].name = longTeam
  overview.standings[0].teamName = longTeam
  overview.tours[0].matches[0].homeTeamName = longTeam

  const teams = [
    { id: 20, name: longTeam, city: 'Богородск', active: true },
    { id: 21, name: 'Бета', city: 'Ногинск', active: true },
  ]
  const players = [
    { id: 201, fullName: longPlayer, currentTeamName: longTeam, isGoalkeeper: false, goals: 2, yellowCards: 1, redCards: 0 },
    { id: 202, fullName: 'Борис Второй', currentTeamName: 'Бета', isGoalkeeper: true, goals: 0, yellowCards: 0, redCards: 0 },
  ]
  const hall = {
    competitionId: 11, seasonId: 1, seasonName: activeSeason.name,
    competitionName: 'Чемпионат', competitionType: 'CHAMPIONSHIP', formation: '1-2-1',
    awards: [
      { id: 1, code: 'CHAMPION', title: 'Чемпион', winnerType: 'TEAM', teamId: 20, winnerName: longTeam },
      { id: 2, code: 'SILVER', title: 'Серебряный призёр', winnerType: 'TEAM', teamId: 21, winnerName: 'Бета' },
      { id: 3, code: 'BEST_PLAYER', title: 'Лучший игрок', winnerType: 'PLAYER', playerId: 201, winnerName: longPlayer, teamName: longTeam },
    ],
    slots: [
      { id: 1, playerId: 201, playerName: longPlayer, teamId: 20, teamName: longTeam, teamShortName: 'Альфа', positionLabel: 'ВР', xPercent: 50, yPercent: 88 },
      { id: 2, playerId: 202, playerName: 'Борис Второй', teamId: 21, teamName: 'Бета', teamShortName: 'Бета', positionLabel: 'НАП', xPercent: 50, yPercent: 24 },
    ],
  }

  await page.context().route('http://127.0.0.1:8080/api/**', async route => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname
    const send = json => route.fulfill({ json })

    if (path === '/api/seasons') {
      return send([activeSeason, { ...activeSeason, id: 2, name: 'Сезон 2025', status: 'CLOSED' }])
    }
    if (path === '/api/seasons/2/competitions') {
      return send([{ id: 2, seasonId: 2, name: 'Чемпионат 2025', type: 'CHAMPIONSHIP' }])
    }
    if (path === '/api/seasons/1/overview') return send(overview)
    if (path === '/api/seasons/2/overview') return send(seasonOverview)
    if (path === '/api/seasons/2/player-stats') return send([])
    if (path === '/api/teams') return send(teams)
    if (path === '/api/teams/20' || path === '/api/teams/alpha') {
      return send({ ...teams[0], seasons: [{ id: 1, name: activeSeason.name }], recentMatches: [] })
    }
    if (path.startsWith('/api/teams/') && request.method() === 'GET' && !path.endsWith('/roster')) {
      return send({ ...teams[0], seasons: [{ id: 1, name: activeSeason.name }], recentMatches: [] })
    }
    if (path.endsWith('/roster')) {
      return send({ status: 'APPROVED', players: players.map(player => ({ id: player.id, fullName: player.fullName })) })
    }
    if (path === '/api/players') {
      const query = (url.searchParams.get('name') || '').toLowerCase()
      const content = players.filter(player => player.fullName.toLowerCase().includes(query))
      return send({ content, number: 0, totalPages: 1, totalElements: content.length, last: true })
    }
    if (path === '/api/players/201') return send(players[0])
    if (path === '/api/players/201/history') {
      return send({ history: [{ teamId: 20, teamName: longTeam, validFrom: '2025-01-01', validTo: null, active: true }] })
    }
    if (path === '/api/discipline') {
      return send({
        competition: { id: 1, name: 'Чемпионат', yellowThreshold: 4 },
        players: [{
          player_id: 201, player_name: longPlayer, team_id: 20, team_name: longTeam,
          yellow_cards: 4, red_cards: 1, remaining_matches: 2,
        }],
        adjustments: [],
      })
    }
    if (path === '/api/hall-of-fame') return send([hall])
    if (path === '/api/notifications/public') {
      return send({
        items: Array.from({ length: 10 }, (_, index) => ({
          id: 100 - index,
          eventType: 'TOUR_PUBLISHED',
          title: 'Объявление ' + (index + 1),
          summary: 'Опубликовано расписание очередного тура чемпионата.',
          body: '<p>' + 'Подробная информация о расписании и местах проведения матчей. '.repeat(30) + '</p>',
          severity: 'INFO',
          createdAt: '2026-09-06T09:30:00Z',
        })),
        pageNumber: 0, pageSize: 10, totalElements: 10, totalPages: 1,
      })
    }
    if (path === '/api/matches/101' && request.method() === 'GET') return send(match)
    if (path.startsWith('/api/matches/101/lineups/') && request.method() === 'PUT') {
      const payload = request.postDataJSON()
      const all = [...match.homeLineup.players, ...match.homeLineup.availablePlayers]
      const ids = [...payload.starterPlayerIds, ...payload.substitutePlayerIds]
      match.homeLineup.players = ids.map((id, index) => ({
        ...all.find(player => player.playerId === Number(id)),
        isStarter: payload.starterPlayerIds.map(Number).includes(Number(id)),
        sortOrder: index + 1,
      }))
      match.homeLineup.availablePlayers = all.filter(player => !ids.map(Number).includes(player.playerId))
      return send(match)
    }
    return route.fallback()
  })
}

test('mobile home, season selection, tours, standings and match fit the viewport', async ({ page }) => {
  await setupPublic(page)
  await page.goto('/')
  const matchLink = page.getByRole('link', { name: /Альфа.*Бета/ })
  await expectAction(page, matchLink)
  await expectNoHorizontalOverflow(page)

  const context = await openSeasonContext(page)
  const season = context.getByRole('combobox', { name: 'Сезон', exact: true })
  await expect(season).toHaveValue('1')
  await expectAction(page, season)
  await season.selectOption('2')
  await expect(context.getByRole('combobox', { name: 'Турнир', exact: true })).toHaveValue('2')
  await expect(context.locator('summary')).toContainText('Сезон 2025')
  await season.selectOption('1')
  await expect(context.getByRole('combobox', { name: 'Турнир', exact: true })).toHaveValue('1')
  await context.locator('summary').click()
  await expect(season).toBeHidden()

  await expectAction(page, page.getByLabel('Выбрать тур'))
  await expectAction(page, page.getByRole('button', { name: 'Для ВК: Тур 1' }))

  const tabs = page.getByRole('group', { name: 'Раздел чемпионата' })
  await expectAction(page, tabs.getByRole('button', { name: 'Таблица', exact: true }))
  await tabs.getByRole('button', { name: 'Таблица', exact: true }).click()
  const table = page.getByRole('table', { name: 'Таблица сезона' })
  await expect(table).toBeVisible()
  await expect(table).toContainText(longTeam)
  await expectAction(page, page.getByRole('button', { name: 'Шахматка', exact: true }))
  await expectNoHorizontalOverflow(page)

  await tabs.getByRole('button', { name: 'Матчи', exact: true }).click()
  await matchLink.click()
  await expect(page).toHaveURL(/\/matches\/101$/)
  await expect(page.getByRole('heading', { name: 'Альфа — Бета', level: 1 })).toBeAttached()
  await expectAction(page, page.getByRole('link', { name: 'Альфа', exact: true }))
  await expectAction(page, page.getByRole('link', { name: 'Бета', exact: true }))
  await expectNoHorizontalOverflow(page)
})

test('mobile teams and players support search and open profiles', async ({ page }) => {
  await setupPublic(page)
  await page.goto('/teams')
  const teams = page.locator('.teams-row')
  await expect(teams).toHaveCount(2)
  await expectAction(page, teams.first())
  await expectNoHorizontalOverflow(page)

  const teamSearch = page.getByRole('textbox', { name: 'Поиск по названию команды' })
  await teamSearch.fill('Альфа')
  await expect(teams).toHaveCount(1)
  const resetTeams = page.getByRole('button', { name: 'Сбросить поиск' })
  await expectAction(page, resetTeams)
  await resetTeams.click()
  await expect(teams).toHaveCount(2)
  await teams.first().click()
  await expect(page.getByRole('heading', { name: longTeam, level: 1 })).toBeVisible()
  await expectNoHorizontalOverflow(page)
  await page.getByRole('combobox', { name: 'Сезон', exact: true }).selectOption('1')
  await page.getByRole('button', { name: 'Показать заявку' }).click()
  const roster = page.getByRole('dialog')
  await expect(roster).toContainText(longPlayer)
  await expectOverlay(page, roster)
  await expectAction(page, roster.getByRole('button', { name: 'Закрыть' }))
  await roster.getByRole('button', { name: 'Закрыть' }).click()
  await expect(roster).toBeHidden()

  await page.goto('/players')
  const players = page.locator('.players-row')
  await expect(players).toHaveCount(2)
  await expectAction(page, players.first().getByRole('button'))
  await expectNoHorizontalOverflow(page)
  const search = page.getByRole('textbox', { name: 'Поиск по фамилии' })
  await search.fill('Константинопольский')
  await expect(players).toHaveCount(1)
  await expect(players).toContainText(longPlayer)
  await expectAction(page, page.getByRole('button', { name: 'Сбросить поиск' }))
  await expectNoHorizontalOverflow(page)
  await search.fill('Несуществующий')
  await expect(page.getByText('Игроки не найдены')).toBeVisible()
  await page.locator('.catalog-toolbar').getByRole('button', { name: 'Сбросить поиск' }).click()
  await expect(players).toHaveCount(2)
  await players.first().getByRole('button').click()
  await expect(page).toHaveURL(/\/players\/201$/)
  await expect(page.getByRole('heading', { name: longPlayer, level: 1 })).toBeVisible()
  await expectNoHorizontalOverflow(page)
})

test('mobile discipline and Hall of Fame render populated data without overflow', async ({ page }) => {
  await setupPublic(page)
  await page.goto('/discipline')
  await expect(page.getByRole('heading', { name: 'Дисциплинарный центр' })).toBeVisible()
  const player = page.locator('.discipline-page').getByRole('link', { name: longPlayer })
  await expectAction(page, player)
  await expectNoHorizontalOverflow(page)

  await page.goto('/hall-of-fame')
  await expect(page.getByRole('heading', { name: 'Зал славы', level: 1, exact: true })).toBeVisible()
  await expect(page.locator('.hall-player')).toHaveCount(2)
  await expectAction(page, page.getByRole('combobox', { name: 'Сезон' }))
  await expectAction(page, page.getByRole('combobox', { name: 'Турнир' }))
  await expectAction(page, page.locator('.hall-podium a').first())
  await expectNoHorizontalOverflow(page)
})

test('mobile sign-in, registration and recovery dialogs fit and close', async ({ page }) => {
  await setupPublic(page)
  await page.goto('/')
  const launch = page.getByRole('banner').getByRole('button', { name: /^Войти/ })
  await expectAction(page, launch)
  await launch.click()
  const dialog = page.getByRole('dialog', { name: 'Авторизация' })
  await expectOverlay(page, dialog)
  await expectAction(page, dialog.getByRole('button', { name: 'Войти', exact: true }))

  await dialog.getByRole('tab', { name: 'Регистрация' }).click()
  await expect(dialog.getByLabel('Имя')).toBeVisible()
  await expectOverlay(page, dialog)
  await expectAction(page, dialog.getByRole('button', { name: 'Зарегистрироваться' }))

  await dialog.getByRole('tab', { name: 'Вход' }).click()
  await dialog.getByRole('button', { name: 'Забыли пароль?' }).click()
  const recovery = page.getByRole('dialog', { name: 'Восстановление доступа' })
  await expectOverlay(page, recovery)
  await expectAction(page, recovery.getByRole('button', { name: 'Сбросить пароль' }))
  await recovery.getByRole('button', { name: 'Закрыть', exact: true }).click()
  await expect(page.getByRole('dialog')).toBeHidden()

  await launch.click()
  await expect(dialog).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(dialog).toBeHidden()
  await expectNoHorizontalOverflow(page)
})

test('mobile notifications popover and message reader fit and close', async ({ page }) => {
  await setupPublic(page)
  await page.goto('/')
  const bell = page.locator('.notification-bell')
  await expectAction(page, bell)
  await bell.click()
  const popover = page.locator('.notification-popover')
  await expect(popover.locator('.notification-item-main')).toHaveCount(10)
  await expectOverlay(page, popover)
  await expectAction(page, popover.getByRole('button', { name: 'Закрыть', exact: true }))

  await popover.locator('.notification-item-main').first().click()
  await expect(popover.getByRole('heading', { name: 'Объявление 1' })).toBeVisible()
  await expectOverlay(page, popover)
  await popover.getByRole('button', { name: 'Назад' }).click()
  await expect(popover.locator('.notification-item-main')).toHaveCount(10)
  await popover.getByRole('button', { name: 'Закрыть', exact: true }).click()
  await expect(popover).toBeHidden()
  await expect(bell).toHaveAttribute('aria-expanded', 'false')

  await bell.click()
  await expect(popover).toBeVisible()
  await popover.getByRole('button', { name: 'Закрыть', exact: true }).focus()
  await page.keyboard.press('Escape')
  await expect(popover).toBeHidden()
  await expectNoHorizontalOverflow(page)
})

test('mobile team representative edits and saves the match roster', async ({ page }) => {
  await setupPublic(page, 'TEAM_REP')
  await page.goto('/')
  const cabinet = page.locator('.league-header .mobile-team-rep-link')
  await expectAction(page, cabinet)
  await cabinet.click()
  await expect(page).toHaveURL(/\/team-rep-dashboard$/)
  await page.getByLabel('Выберите сезон для просмотра заявки').selectOption('1')
  await expect(page.getByText('Заявка: Черновик')).toBeVisible()
  await expectAction(page, page.getByRole('button', { name: 'Добавить игрока' }))
  await expectNoHorizontalOverflow(page)

  await page.goto('/matches/101')
  const edit = page.getByRole('button', { name: 'Изменить состав' })
  await expectAction(page, edit)
  await edit.click()
  const modal = page.locator('.lineup-modal')
  await expectOverlay(page, modal)
  const save = modal.getByRole('button', { name: 'Сохранить состав' })
  await expectInsideViewport(page, save, { scroll: false })
  await modal.getByRole('button', { name: 'Закрыть', exact: true }).click()
  await expect(modal).toBeHidden()

  await edit.click()
  await expectOverlay(page, modal)
  const first = modal.getByRole('group', { name: 'Алексей Первый' })
  const second = modal.getByRole('group', { name: longPlayer })
  await expectAction(page, first.getByRole('button', { name: 'Запасной' }))
  await first.getByRole('button', { name: 'Запасной' }).click()
  await expectAction(page, second.getByRole('button', { name: 'Основной' }))
  await second.getByRole('button', { name: 'Основной' }).click()
  await expect(second.getByRole('button', { name: 'Основной' })).toHaveAttribute('aria-pressed', 'true')
  await expect(save).toBeEnabled()
  await expectInsideViewport(page, save, { scroll: false })
  await expectAction(page, save)
  const saved = page.waitForRequest(request => request.url().includes('/api/matches/101/lineups/') && request.method() === 'PUT')
  await save.click()
  expect((await saved).postDataJSON()).toMatchObject({ starterPlayerIds: [203], substitutePlayerIds: [201] })
  await expect(modal).toBeHidden()
  await expect(page.getByText('Состав матча сохранён.')).toBeVisible()
  await expectNoHorizontalOverflow(page)
})

test('mobile referee reaches administration and saves a match protocol', async ({ page }) => {
  await setupPublic(page, 'REFEREE')
  await page.goto('/')
  const nav = await openLeagueNavigation(page)
  const admin = nav.getByRole('link', { name: 'Админ-панель' })
  await expectAction(page, admin)
  await expectNoHorizontalOverflow(page)
  await admin.click()
  await expect(page).toHaveURL(/\/admin$/)
  await expect(page.getByRole('heading', { name: 'Админ-панель' })).toBeVisible()
  await expectNoHorizontalOverflow(page)

  await page.goto('/matches/101')
  await expect(page.getByRole('heading', { name: 'Протокол матча' })).toBeVisible()
  const player = page.locator('.lineup-item').filter({ hasText: 'Алексей Первый' })
  const increase = player.getByRole('button', { name: 'Увеличить: Желтые карточки, Алексей Первый' })
  await expectAction(page, increase)
  await increase.click()
  await expect(player.getByRole('spinbutton', { name: 'Желтые карточки', exact: true })).toHaveValue('1')
  const decrease = player.getByRole('button', { name: 'Уменьшить: Желтые карточки, Алексей Первый' })
  await expectAction(page, decrease)
  await expectNoHorizontalOverflow(page)

  const save = page.getByRole('button', { name: 'Сохранить', exact: true })
  await expectAction(page, save)
  await expectAction(page, page.getByRole('button', { name: 'Подтвердить протокол', exact: true }))
  const saved = page.waitForRequest(request => request.url().endsWith('/api/matches/101/protocol') && request.method() === 'PUT')
  await save.click()
  expect((await saved).postDataJSON().playerStats[0]).toMatchObject({ playerId: 201, yellowCards: 1 })
  await expect(page.getByText('Протокол сохранен.')).toBeVisible()
  await expectNoHorizontalOverflow(page)
})

