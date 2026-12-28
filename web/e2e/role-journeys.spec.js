import { allEndpoints } from '../src/data/apiExplorerCatalog.js'
import { expect, test } from '@playwright/test'
import { mockProductBackend, restoreSession } from './helpers/product.js'
import { openAdminSection, openLeagueNavigation, openSeasonContext } from './helpers/navigation.js'

test('болельщик: сезон → тур → матч → информация о лиге', async ({ page }) => {
  await mockProductBackend(page)
  await page.goto('/')

  const context = await openSeasonContext(page)
  await expect(context.getByRole('combobox', { name: 'Сезон', exact: true })).toHaveValue('1')
  if (page.viewportSize().width <= 640) await context.locator('summary').click()
  if (page.viewportSize().width <= 1000) {
    await page.getByRole('group', { name: 'Раздел чемпионата' }).getByRole('button', { name: 'Таблица', exact: true }).click()
  }
  await expect(page.getByRole('table', { name: 'Таблица сезона' })).toContainText('Альфа')
  if (page.viewportSize().width <= 1000) {
    await page.getByRole('group', { name: 'Раздел чемпионата' }).getByRole('button', { name: 'Матчи', exact: true }).click()
  }

  await expect(page.getByLabel('Выбрать тур')).toHaveValue('11')
  if (page.viewportSize().width > 1000) {
    const single = page.locator('.single-game .match-pair')
    await single.hover()
    await expect(single).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)')
    await expect(single.locator('.match-result time')).toHaveCSS('text-decoration-line', 'underline')
  }
  await page.getByRole('link', { name: /Альфа.*Бета/ }).click()
  await expect(page).toHaveURL(/\/matches\/101$/)
  await expect(page.getByRole('link', { name: 'Альфа', exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Бета', exact: true })).toBeVisible()

  const nav = await openLeagueNavigation(page)
  await nav.getByRole('link', { name: 'О лиге' }).click()
  await expect(page.getByRole('heading', { name: 'Ответственные лица' })).toBeVisible()
  await expect(page.getByText('Сергей Руководитель')).toBeVisible()
})

test('представитель команды: кабинет → сезонная заявка → трансферы', async ({ page }) => {
  await restoreSession(page, 'TEAM_REP')
  await page.goto('/')

  await page.getByRole('button', { name: /Анна Представитель.*Альфа/ }).click()
  await page.getByRole('button', { name: /Роли и команды/ }).click()
  if (page.viewportSize().width <= 1000) {
    await expect(page.locator('.league-header .mobile-team-rep-link')).toBeVisible()
    await expect(page.locator('.league-header .mobile-team-rep-link')).toHaveAttribute('href', '/team-rep-dashboard')
  }
  await page.getByRole('link', { name: 'Кабинет команды', exact: true }).click()
  await expect(page).toHaveURL(/\/team-rep-dashboard$/)
  await expect(page.getByRole('heading', { name: 'Кабинет сезонных заявок команды' })).toBeVisible()

  await page.getByLabel('Выберите сезон для просмотра заявки').selectOption('1')
  await expect(page.getByText('Заявка: Черновик')).toBeVisible()
  await page.getByRole('button', { name: 'Показать состав' }).click()
  await expect(page.getByText('Алексей Первый')).toBeVisible()

  await page.getByRole('button', { name: 'Трансферы' }).click()
  await expect(page).toHaveURL(/\/team-rep-transfers$/)
  await page.getByLabel('Выберите сезон').selectOption('1')
  await expect(page.getByText('Окно открыто', { exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Заявки и история' })).toBeVisible()
  await expect(page.getByText('Иван Соколов')).toBeVisible()
  await expect(page.getByText('Трансфер одобрен')).toBeVisible()
  await expect(page.getByText('Трансфер отклонен')).toBeVisible()
  await expect(page.getByText('Трансфер отозван')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Отозвать' })).toBeVisible()
})

test('рефери: матч из тура → заполнение и сохранение протокола', async ({ page }) => {
  await restoreSession(page, 'REFEREE')
  await page.goto('/')

  const nav = await openLeagueNavigation(page)
  await expect(nav.getByRole('link', { name: 'Админ-панель' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'API Explorer' })).toHaveCount(0)
  await expect(page.getByLabel('Выбрать тур')).toHaveValue('11')
  await page.getByRole('link', { name: /Альфа.*Бета/ }).click()
  await expect(page).toHaveURL(/\/matches\/101$/)

  await expect(page.getByRole('heading', { name: 'Протокол матча' })).toBeVisible()
  await expect(page.getByText('REFEREE', { exact: true })).toBeVisible()

  const saveRequest = page.waitForRequest(
    (request) => request.url().endsWith('/api/matches/101/protocol') && request.method() === 'PUT',
  )
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click()
  expect((await saveRequest).postDataJSON().status).toBe('FINISHED')
  await expect(page.getByText('Протокол сохранен.')).toBeVisible()
})

test('супер-админ: управление доступом → API Explorer', async ({ page }) => {
  await restoreSession(page, 'SUPER_ADMIN')
  await page.goto('/')

  const nav = await openLeagueNavigation(page)
  await nav.getByRole('link', { name: 'Админ-панель' }).click()
  await expect(page).toHaveURL(/\/admin$/)
  await openAdminSection(page, 'roles', 'Роли и доступ')

  await expect(page.getByRole('heading', { name: 'Роли и доступ' })).toBeVisible()
  await page.locator('.access-results-field select').selectOption('user@example.com')
  await page.getByRole('button', { name: 'Открыть', exact: true }).click()
  await expect(page.getByText('Пользователь Лиги', { exact: true })).toBeVisible()
  await expect(page.locator('strong', { hasText: /^Пользователь$/ })).toBeVisible()

  const adminNav = await openLeagueNavigation(page)
  await adminNav.getByRole('link', { name: 'API Explorer' }).click()
  await expect(page).toHaveURL(/\/api-explorer$/)
  await expect(page.getByRole('heading', { name: 'API Explorer' })).toBeVisible()
  await expect(page.locator('.api-endpoint-row')).toHaveCount(allEndpoints.length)
})

test('вторая ЖК автоматически показывает удаление, исправление возвращает поле прямой КК', async ({ page }) => {
  await restoreSession(page, 'REFEREE')
  await page.goto('/matches/101')
  const player = page.locator('.lineup-item').filter({ hasText: 'Алексей Первый' })
  const yellow = player.getByRole('spinbutton', { name: 'Желтые карточки', exact: true })
  const red = player.getByRole('spinbutton', { name: 'Красные карточки', exact: true })
  await expect(yellow).toHaveAttribute('max', '2')
  await expect(red).toHaveAttribute('max', '1')
  await yellow.fill('2')
  await expect(player.getByRole('img', { name: 'Удаление за вторую ЖК' })).toBeVisible()
  await expect(red).toHaveCount(0)
  await yellow.fill('1')
  await expect(red).toHaveValue('0')
  await red.fill('1')
  await expect(yellow).toHaveAttribute('max', '1')
  await red.fill('0')
  await yellow.fill('2')
  const save = page.waitForRequest(req => req.url().endsWith('/matches/101/protocol') && req.method() === 'PUT')
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click()
  expect((await save).postDataJSON().playerStats[0]).toMatchObject({ playerId: 201, yellowCards: 2, redCards: 0 })
})
