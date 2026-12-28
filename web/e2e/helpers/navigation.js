import { expect } from '@playwright/test'

export async function openLeagueNavigation(page) {
  const nav = page.getByRole('navigation', { name: 'Разделы лиги' })
  await expect(nav).toBeVisible()
  const expand = nav.getByRole('button', { name: 'Ещё', exact: true })
  if (page.viewportSize().width <= 640) {
    await expect(nav.getByRole('button', { name: /^(Ещё|Свернуть)$/ })).toBeVisible()
    if (await expand.isVisible()) {
      await expand.click()
      await expect(nav.getByRole('button', { name: 'Свернуть', exact: true })).toHaveAttribute('aria-expanded', 'true')
    }
  }
  return nav
}

export async function openSeasonContext(page) {
  if (page.viewportSize().width <= 640) {
    const context = page.locator('.context-mobile')
    await expect(context).toBeVisible()
    if (!(await context.evaluate(element => element.open))) {
      await context.locator('summary').click()
    }
    await expect(context).toHaveJSProperty('open', true)
    return context
  }
  return page.locator('.context-desktop')
}

export async function openAdminSection(page, sectionId, desktopLabel) {
  if ((page.viewportSize()?.width || 0) <= 860) {
    const menu = page.getByRole('complementary', { name: 'Разделы админ-панели' }).getByRole('combobox', { name: 'Раздел', exact: true })
    await menu.selectOption(sectionId)
    await expect(menu).toHaveValue(sectionId)
    return
  }
  await page.getByRole('button', { name: desktopLabel, exact: true }).click()
}
