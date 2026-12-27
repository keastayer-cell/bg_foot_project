import { test, expect } from '@playwright/test'

test.skip(({ isMobile }) => isMobile, 'Десктопная сетка Кубка')

const teams = ['Рубин', 'Атлетик', 'Волна', 'Искра'].map((name, i) => ({ id: i + 1, name }))
const cup = {
  id: 2, seasonId: 1, type: 'CUP', name: 'Кубок округа', status: 'ACTIVE',
  teams, playersOnField: 11, regularTieLegs: 2, penaltiesEnabled: true,
}
const first = {
  id: 10, roundCode: 'SEMIFINAL', roundOrder: 1, slotOrder: 1,
  homeTeam: teams[0], awayTeam: teams[1],
  aggregateHomeScore: 2, aggregateAwayScore: 2,
  homePenaltyScore: 3, awayPenaltyScore: 4, winnerTeam: teams[1],
  matches: [
    { id: 101, legNumber: 1, kickoffAt: '2026-08-01T15:30:00Z' },
    { id: 102, legNumber: 2, kickoffAt: '2026-08-09T16:00:00Z' },
  ],
}
const second = {
  id: 11, roundCode: 'SEMIFINAL', roundOrder: 1, slotOrder: 2,
  homeTeam: teams[2], awayTeam: teams[3], matches: [],
}
const final = {
  id: 12, title: 'Финал', roundCode: 'FINAL', roundOrder: 2, slotOrder: 1, matches: [],
  homeSourceTieId: 10, homeTeam: teams[1], awaySourceTieId: 11, awaySourceResult: 'WINNER',
}
const bronze = {
  ...final, id: 13, roundCode: 'THIRD_PLACE', homeTeam: teams[0], awaySourceResult: 'LOSER',
}

async function openCup(page, competition, stats = []) {
  await page.route('http://127.0.0.1:8080/api/**', route => {
    const path = new URL(route.request().url()).pathname
    if (path === '/api/seasons') return route.fulfill({ json: [{ id: 1, name: '2026', status: 'ACTIVE' }] })
    if (path === '/api/seasons/1/competitions') return route.fulfill({ json: [competition] })
    if (path.endsWith('/player-stats')) return route.fulfill({ json: stats })
    return route.fulfill({ json: { items: [], count: 0 } })
  })
  await page.goto('/?season=1&competition=2')
  await expect(page.locator('.tribune-cup')).toBeVisible()
}

test('cup uses the supplied winner and source slots, both fixtures and the bronze match', async ({ page }) => {
  await openCup(page, { ...cup, thirdPlaceEnabled: true, ties: [first, second, final, bronze] }, [
    { playerId: 5, playerName: 'Иван Петров', teamNames: 'Атлетик', goals: 2, yellowCards: 1, redCards: 0 },
  ])
  const bracket = page.locator('.playoff-stage-shell')
  await expect(bracket.locator('.cup-tie')).toHaveCount(4)
  await expect(bracket.locator('.cup-winner')).toContainText('Атлетик')
  await expect(bracket.locator('.cup-winner')).toContainText('2 (4)')
  await expect(bracket.locator('a[href="/matches/101"]')).toContainText('18:30 МСК')
  await expect(bracket.locator('a[href="/matches/102"]')).toContainText('19:00 МСК')
  await expect(bracket.locator('.cup-final')).toContainText('Победитель полуфинала 2')
  await expect(bracket.locator('.is-third-place')).toContainText('Проигравший в полуфинале 2')
  await expect(bracket.locator('.playoff-connectors path')).toHaveCount(2)
  await expect(page.getByRole('row', { name: /Иван Петров/ })).toContainText('Атлетик')
  const championship = await bracket.locator('.cup-final').boundingBox()
  const consolation = await bracket.locator('.is-third-place').boundingBox()
  expect(championship.y + championship.height).toBeLessThan(consolation.y)
})

test('cup with no draw shows an empty state without phantom fixtures', async ({ page }) => {
  await openCup(page, { ...cup, ties: [] })
  await expect(page.getByText('Жеребьёвка Кубка пока не проведена.')).toBeVisible()
  await expect(page.locator('.cup-tie')).toHaveCount(0)
})

test('a cup with just a final stays compact and links only the scheduled match', async ({ page }) => {
  await openCup(page, {
    ...cup, teams: teams.slice(0, 2), regularTieLegs: 1,
    ties: [{ id: 20, roundCode: 'FINAL', title: 'Финал', homeTeam: teams[0], awayTeam: teams[1], matches: [first.matches[0]] }],
  })
  await expect(page.locator('.cup-final')).toHaveAttribute('href', '/matches/101')
  await expect(page.locator('.cup-final')).toContainText('Рубин')
  const size = await page.locator('.playoff-stage-shell').boundingBox()
  expect(size.height).toBeLessThan(320)
})
