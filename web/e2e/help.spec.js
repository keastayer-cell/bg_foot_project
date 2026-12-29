import { expect, test } from '@playwright/test'
import { mockProductBackend, restoreSession } from './helpers/product.js'
import { openLeagueNavigation } from './helpers/navigation.js'

test('public help searches all roles and shares a specific answer', async ({ page }, info) => {
  if (!info.project.metadata.mobile) await page.setViewportSize({ width: 1440, height: 900 })
  await mockProductBackend(page)
  await page.addInitScript(() => Object.defineProperty(navigator, 'clipboard', {
    value: { writeText: async text => { window.lastCopy = text } },
  }))
  await page.goto('/')
  const nav = await openLeagueNavigation(page)
  await nav.getByRole('link', { name: 'Справка' }).click()
  const roles = page.getByRole('navigation', { name: 'Памятки по ролям' })
  await expect(roles.locator('[aria-current=page]')).toHaveText('Болельщику')
  await roles.getByText('Представителю').click()
  await page.getByRole('button', { name: 'Копировать памятку' }).click()
  expect(await page.evaluate(() => window.lastCopy)).toContain('Отправить на проверку')
  const search = page.getByRole('searchbox')
  await search.fill('дисквалификация')
  await expect(page.locator('#help-cards')).toBeVisible()
  await search.fill('несуществующееслово')
  await expect(page.getByText(/Ничего не найдено/)).toBeVisible()
  await search.fill('ошибке')
  const faq = page.locator('#help-correction')
  await faq.locator('summary').click()
  await faq.getByRole('button', { name: 'Скопировать ссылку' }).click()
  await page.goto(await page.evaluate(() => window.lastCopy))
  await expect(faq.locator('p')).toBeInViewport()
  await expect(roles.locator('[aria-current=page]')).toHaveText('Судье')
  await expect(page.locator('body')).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('help.png'), fullPage: true })
})

test('referee sees their guide and can switch roles', async ({ page }) => {
  await restoreSession(page, 'REFEREE')
  await page.goto('/help')
  const roles = page.getByRole('navigation', { name: 'Памятки по ролям' })
  await expect(roles.locator('[aria-current=page]')).toHaveText('Судье')
  await roles.getByText('Организатору').click()
  await expect(page.locator('.help li').first()).toContainText('Сезоны')
  await page.goto('/matches/101')
  await expect(page.getByRole('link', { name: 'Как заполнить протокол?' })).toHaveAttribute('href', '/help?role=referee')
})
