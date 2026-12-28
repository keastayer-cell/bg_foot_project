import { beforeEach, describe, expect, it } from 'vitest'
import {
  clearMatchDraft, loadMatchDraft, saveMatchDraft, matchDraftKey,
  isValidProtocolDraft, isValidRosterDraft, protocolDraftData,
} from '../matchDraftStorage'

let storage
const roster = { matchId: 101, kind: 'roster', role: 'TEAM_REP', teamId: 20, userId: 2 }
const protocol = { matchId: 101, kind: 'protocol', role: 'REFEREE', userId: 3 }
const data = { starters: ['1', '2'], substitutes: ['3'] }

beforeEach(() => {
  const values = new Map()
  storage = {
    getItem: (key) => values.has(key) ? values.get(key) : null,
    setItem: (key, value) => values.set(key, String(value)),
    removeItem: (key) => values.delete(key),
  }
})

describe('match draft storage', () => {
  it('saves, loads and clears a draft with its timestamp', () => {
    expect(loadMatchDraft(roster, { storage })).toBeNull()
    expect(saveMatchDraft(roster, data, { storage, base: 'server' })).toBe(true)
    const loaded = loadMatchDraft(roster, { storage, validate: isValidRosterDraft })
    expect(loaded).toMatchObject({ version: 1, data, base: 'server' })
    expect(loaded.savedAt).toBeGreaterThan(0)
    expect(clearMatchDraft(roster, { storage })).toBe(true)
    expect(loadMatchDraft(roster, { storage })).toBeNull()
  })

  it('isolates drafts by match, kind, role, team and user', () => {
    saveMatchDraft(roster, data, { storage })
    const others = [
      { ...roster, matchId: 102 },
      { ...roster, teamId: 21 },
      { ...roster, role: 'SUPER_ADMIN' },
      { ...roster, userId: 4 },
      { ...protocol, matchId: 101 },
      { ...roster, kind: 'protocol' },
    ]
    for (const scope of others) {
      expect(matchDraftKey(scope)).not.toBe(matchDraftKey(roster))
      expect(loadMatchDraft(scope, { storage })).toBeNull()
      saveMatchDraft(scope, { value: matchDraftKey(scope) }, { storage })
    }
    clearMatchDraft(roster, { storage })
    for (const scope of others) {
      expect(loadMatchDraft(scope, { storage }).data).toEqual({ value: matchDraftKey(scope) })
    }
  })

  it.each([
    '{broken',
    'null',
    '[]',
    '"text"',
    JSON.stringify({ version: 1, savedAt: 1, data: [] }),
    JSON.stringify({ version: 2, savedAt: 1, data }),
    JSON.stringify({ version: 1, savedAt: 1, data: { starters: ['1'], substitutes: ['1'] } }),
  ])('removes corrupted draft %s', (raw) => {
    storage.setItem(matchDraftKey(roster), raw)
    expect(loadMatchDraft(roster, { storage, validate: isValidRosterDraft })).toBeNull()
    expect(storage.getItem(matchDraftKey(roster))).toBeNull()
  })

  it('stores and validates protocol drafts including technical defeats', () => {
    const draft = protocolDraftData({
      homeScore: 0, awayScore: 3, homeTechnicalDefeat: true, awayTechnicalDefeat: false,
      notes: 'Неявка', chiefRefereeId: '3', assistantRefereeOneId: '', assistantRefereeTwoId: '',
      bestPlayerId: null,
      playerStats: [{ teamId: 20, playerId: 1, goals: 0, penaltyGoals: 0, missedPenalties: 0, ownGoals: 0, yellowCards: '', redCards: 0 }],
    })
    saveMatchDraft(protocol, draft, { storage })
    expect(loadMatchDraft(protocol, { storage, validate: isValidProtocolDraft }).data).toEqual(draft)
    expect(isValidProtocolDraft({ ...draft, awayTechnicalDefeat: true })).toBe(false)
  })

  it('handles unavailable storage and incomplete scopes', () => {
    const blocked = {
      getItem() { throw new Error('blocked') },
      setItem() { throw new Error('quota') },
      removeItem() { throw new Error('blocked') },
    }
    expect(saveMatchDraft(roster, data, { storage: blocked })).toBe(false)
    expect(loadMatchDraft(roster, { storage: blocked })).toBeNull()
    expect(clearMatchDraft(roster, { storage: blocked })).toBe(false)
    expect(matchDraftKey({ ...roster, teamId: null })).toBeNull()
    expect(saveMatchDraft({}, data, { storage })).toBe(false)
  })
})
