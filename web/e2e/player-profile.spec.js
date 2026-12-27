import { test, expect } from '@playwright/test'

test('player profile opens from keyboard, shows history and links back to the source', async ({ page }, testInfo) => {
  await page.route('http://127.0.0.1:8080/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    const player = { id: 1, fullName: 'Александр Сергеевич Белов', currentTeamName: 'Атлетик Богородск', isGoalkeeper: true, goals: 0, yellowCards: 2, redCards: 0 }
    let json = []
    if (path === '/api/players') json = { content: [player], number: 0, totalElements: 1, totalPages: 1, last: true }
    if (path === '/api/players/1') json = player
    if (path === '/api/players/1/history') json = { history: [{ teamId: 1, teamName: 'Атлетик Богородск', validFrom: '2025-01-01', validTo: null, active: true }] }
    await route.fulfill({ json })
  })
  await page.goto('/players')
  const trigger = page.getByRole('button', { name: /Александр Сергеевич Белов/ })
  await trigger.focus()
  await page.keyboard.press('Enter')
  await expect(page).toHaveURL(/\/players\/1$/)
  const profile = page.getByRole('main')
  const heading = profile.getByRole('heading', { name: 'Александр Сергеевич Белов', level: 1 })
  await expect(heading).toBeVisible()
  await expect(page.getByText(/Дата рождения|Место жительства/)).toHaveCount(0)
  await expect(profile.getByText('Вратарь')).toBeVisible()
  await expect(profile.getByText('Богородск', { exact: true })).toHaveCount(0)
  const history = profile.getByRole('article').filter({ hasText: 'История команд' })
  await expect(history.getByText('Атлетик Богородск')).toBeVisible()
  await expect(history.getByText('01.01.2025 — сейчас')).toBeVisible()
  const dimensions = await profile.evaluate((element) => ({ width: element.clientWidth, scroll: element.scrollWidth }))
  expect(dimensions.scroll).toBeLessThanOrEqual(dimensions.width)
  await profile.screenshot({ path: testInfo.outputPath('player-profile.png') })

  await page.reload()
  await expect(heading).toBeVisible()
  await profile.getByRole('link', { name: 'Игроки' }).click()
  await expect(page).toHaveURL(/\/players$/)
  await page.goto('/players/1?from=hall-of-fame')
  await profile.getByRole('link', { name: 'Зал славы' }).click()
  await expect(page).toHaveURL(/\/hall-of-fame$/)
})
