import { afterEach, expect, it, vi } from 'vitest'
import { useMatchPage } from './useMatchPage'

vi.mock('vue-router', () => ({ useRoute: () => ({ params: {} }) }))
vi.mock('../store/auth', () => ({
  useAuth: () => ({ hasRole: role => role === 'REFEREE' }),
}))
afterEach(() => vi.unstubAllGlobals())

function editor() {
  vi.stubGlobal('window', { history: {} })
  const page = useMatchPage()
  const lineup = id => ({ teamId: id, players: [{ playerId: id }], submittedAt: '2026-06-01T14:00:00Z' })
  const events = ['GOAL', 'PENALTY_GOAL', 'MISSED_PENALTY', 'OWN_GOAL', 'YELLOW_CARD', 'SECOND_YELLOW_RED']
    .map(eventType => {
      const teamId = eventType === 'OWN_GOAL' ? 2 : 1
      return { eventType, teamId, playerId: teamId }
    })
  page.match.value = {
    homeTeam: { id: 1 }, awayTeam: { id: 2 }, homeLineup: lineup(1), awayLineup: lineup(2),
    protocol: {
      status: 'FINISHED', homeScore: 3, awayScore: 0, bestPlayerId: 1, events,
      startedAt: '2026-06-01T15:00:00Z', finishedAt: '2026-06-01T16:45:00Z',
    },
  }
  page.syncProtocolDraft(page.match.value)
  return page
}

it('keeps penalties, own goals, second cautions and match metadata on correction', () => {
  const page = editor()
  expect(page.protocolDraft.value.playerStats[0].goals).toBe(1)
  const payload = page.buildProtocolPayload(true)
  expect(payload).toMatchObject({
    homeScore: 3, awayScore: 0, bestPlayerId: 1,
    startedAt: '2026-06-01T15:00:00Z', finishedAt: '2026-06-01T16:45:00Z',
    playerStats: [
      { goals: 2, penaltyGoals: 1, missedPenalties: 1, yellowCards: 2, redCards: 0 },
      { goals: 0, ownGoals: 1 },
    ],
  })
})

it('keeps missed penalties out of the score and rejects double counting', () => {
  const page = editor()
  page.protocolDraft.value.playerStats[0].missedPenalties = 2
  expect(page.sumGoals(1)).toBe(3)
  page.protocolDraft.value.homeScore = 4
  expect(() => page.buildProtocolPayload(true)).toThrow('Сумма голов')
})

it('clears all personal events for a technical result', () => {
  const page = editor()
  page.toggleTechnicalDefeat('home', true)
  const payload = page.buildProtocolPayload(true)
  expect(payload.playerStats.some(page.hasAnyProtocolStats)).toBe(false)
  expect(payload).toMatchObject({ homeScore: 0, awayScore: 3 })
})

it('does not offer reopening to a referee', () => {
  const page = editor()
  page.match.value.protocol.status = 'VERIFIED'
  expect(page.canReopenVerifiedProtocol.value).toBe(false)
  expect(page.showProtocolEditor.value).toBe(false)
})
