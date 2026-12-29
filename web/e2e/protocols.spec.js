import { test, expect } from '@playwright/test'
import { restoreSession } from './helpers/product.js'
import { openAdminSection } from './helpers/navigation.js'

test('судья скачивает раздел или весь сезон и видит недостающие протоколы', async ({ page }, info) => {
  await restoreSession(page, 'REFEREE')
  await page.route('**/api/seasons/1/protocols/summary', route => route.fulfill({ json: [
    { key: 'regular', label: 'Чемпионат', verified: 90, total: 90, pending: [] },
    { key: 'playoff', label: 'Плей-офф', verified: 7, total: 7, pending: [] },
    { key: 'cup-7', label: 'Кубок · Открытый', verified: 2, total: 3, pending: [
      { matchId: 101, tour: 'Финал', home: 'Альфа', away: 'Бета', status: 'FINISHED', kickoffAt: '2026-08-01T15:00:00Z' },
    ] },
  ] }))
  await page.route('**/api/seasons/1/protocols/export*', route => route.fulfill({
    contentType: 'application/zip', body: 'PK',
  }))
  await page.goto('/admin')
  await openAdminSection(page, 'protocols', 'Протоколы')
  const panel = page.locator('.protocol-register')
  await expect(panel).toContainText('99 из 100')
  await expect(panel.getByRole('link', { name: /Альфа/ })).toHaveAttribute('href', '/matches/101')
  await expect(panel).toContainText('18:00 МСК')
  await page.screenshot({ path: info.outputPath('register.png'), fullPage: true })
  for (const [name, filter] of [[/Скачать ZIP · Кубок/, '?section=cup-7'], [/Скачать весь сезон/, '']]) {
    const request = page.waitForRequest('**/api/seasons/1/protocols/export*')
    const file = page.waitForEvent('download')
    await panel.getByRole('button', { name }).click()
    expect(new URL((await request).url()).search).toBe(filter)
    expect((await file).suggestedFilename()).toMatch(/\.zip$/)
  }
})

test('разовая бригада матча и возврат к выбору из списка', async ({ page }, info) => {
  await restoreSession(page, 'REFEREE')
  await page.goto('/matches/101')
  const grid = page.locator('.protocol-referee-grid')
  const geometry = () => grid.locator('select, input').evaluateAll(fields => fields.map(field => {
    const { x, y, width, height } = field.getBoundingClientRect()
    return [x, y, width, height]
  }))
  await expect(grid.locator('select')).toHaveCount(3)
  await page.evaluate(() => document.fonts.ready)
  await grid.scrollIntoViewIfNeeded()
  const original = await geometry()
  await grid.locator('#chiefReferee').selectOption('guest')
  const chief = grid.getByRole('textbox', { name: 'Главный арбитр — ФИО' })
  await expect(chief).toBeFocused()
  expect(await geometry()).toEqual(original)
  await grid.screenshot({ path: info.outputPath('single.png') })
  for (const key of ['assistantRefereeOne', 'assistantRefereeTwo']) {
    await grid.locator('#' + key).selectOption('guest')
  }
  const save = page.getByRole('button', { name: 'Сохранить', exact: true })
  await save.click()
  await expect(page.getByText(/укажите ФИО судьи/i)).toBeVisible()
  const inputs = page.locator('.protocol-referee-grid input')
  await inputs.nth(0).fill('Иванов Иван')
  await inputs.nth(1).fill('Петров Пётр')
  await inputs.nth(2).fill('Сидоров Максим')
  await page.locator('.protocol-referee-grid').screenshot({ path: info.outputPath('officials.png') })
  await grid.getByRole('button', { name: 'Помощник 2 — вернуться к списку' }).click()
  await expect(grid.locator('select#assistantRefereeTwo')).toBeFocused()
  await expect(grid.locator('select#assistantRefereeTwo')).toHaveValue('')
  await expect(inputs.nth(0)).toHaveValue('Иванов Иван')
  const request = page.waitForRequest(req => req.url().endsWith('/101/protocol') && req.method() === 'PUT')
  await save.click()
  expect((await request).postDataJSON()).toMatchObject({
    chiefRefereeId: null, chiefRefereeName: 'Иванов Иван', assistantRefereeOneName: 'Петров Пётр',
    assistantRefereeTwoName: null, assistantRefereeTwoId: null,
  })
})
