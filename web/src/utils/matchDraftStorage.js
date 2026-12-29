const PREFIX = 'football_stats_match_draft:v1:'

function isObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
}

function storageOrDefault(storage) {
  if (storage) return storage
  return globalThis.localStorage
}

export function matchDraftKey({ matchId, kind, role, teamId = null, userId = null } = {}) {
  if (matchId === null || matchId === undefined || matchId === '' || !kind || !role) return null
  if (kind === 'roster' && (teamId === null || teamId === undefined || teamId === '')) return null
  const parts = [kind, matchId, role, teamId ?? '', userId ?? ''].map((part) => encodeURIComponent(String(part)))
  return PREFIX + parts.join(':')
}

export function saveMatchDraft(scope, data, { storage, base = null } = {}) {
  const key = matchDraftKey(scope)
  if (!key || !isObject(data)) return false
  try {
    const target = storageOrDefault(storage)
    if (!target) return false
    target.setItem(key, JSON.stringify({ version: 1, savedAt: Date.now(), base, data }))
    return true
  } catch {
    return false
  }
}

export function clearMatchDraft(scope, { storage } = {}) {
  const key = matchDraftKey(scope)
  if (!key) return false
  try {
    const target = storageOrDefault(storage)
    if (!target) return false
    target.removeItem(key)
    return true
  } catch {
    return false
  }
}

export function loadMatchDraft(scope, { storage, validate } = {}) {
  const key = matchDraftKey(scope)
  if (!key) return null
  try {
    const target = storageOrDefault(storage)
    if (!target) return null
    const raw = target.getItem(key)
    if (raw === null) return null
    let parsed = null
    try {
      parsed = JSON.parse(raw)
    } catch {
      // Remove unreadable drafts below.
    }
    let valid = isObject(parsed)
      && parsed.version === 1
      && Number.isFinite(parsed.savedAt)
      && parsed.savedAt > 0
      && isObject(parsed.data)
    if (valid && validate) {
      try {
        valid = Boolean(validate(parsed.data))
      } catch {
        valid = false
      }
    }
    if (!valid) {
      clearMatchDraft(scope, { storage: target })
      return null
    }
    return parsed
  } catch {
    return null
  }
}

export const PROTOCOL_STAT_FIELDS = ['goals', 'penaltyGoals', 'missedPenalties', 'ownGoals', 'yellowCards', 'redCards']
const GUEST_FIELDS = ['chiefRefereeName', 'assistantRefereeOneName', 'assistantRefereeTwoName']
const PROTOCOL_FIELDS = [
  'homeScore', 'awayScore', 'homeTechnicalDefeat', 'awayTechnicalDefeat', 'notes',
  'chiefRefereeId', 'assistantRefereeOneId', 'assistantRefereeTwoId', 'bestPlayerId',
]

export function protocolDraftData(draft) {
  const data = {}
  for (const field of PROTOCOL_FIELDS) data[field] = draft?.[field] ?? (field === 'bestPlayerId' ? null : '')
  for (const field of GUEST_FIELDS) data[field] = draft?.[field] ?? ''
  data.playerStats = (draft?.playerStats || []).map((player) => {
    const item = { teamId: player.teamId, playerId: player.playerId }
    for (const field of PROTOCOL_STAT_FIELDS) item[field] = player[field] ?? 0
    return item
  })
  return data
}

const scalar = (value) => value === null || typeof value === 'boolean' || typeof value === 'string' || (typeof value === 'number' && Number.isFinite(value))

export function isValidProtocolDraft(data) {
  if (!isObject(data) || !Array.isArray(data.playerStats)) return false
  if (typeof data.notes !== 'string') return false
  if (typeof data.homeTechnicalDefeat !== 'boolean' || typeof data.awayTechnicalDefeat !== 'boolean') return false
  if (data.homeTechnicalDefeat && data.awayTechnicalDefeat) return false
  if (GUEST_FIELDS.some(key => key in data && typeof data[key] !== 'string')) return false
  if (!PROTOCOL_FIELDS.every((field) => scalar(data[field]))) return false
  return data.playerStats.every((player) => isObject(player)
    && scalar(player.teamId) && player.teamId !== null
    && scalar(player.playerId) && player.playerId !== null
    && PROTOCOL_STAT_FIELDS.every((field) => scalar(player[field]) && player[field] !== null))
}

export function isValidRosterDraft(data) {
  if (!isObject(data) || !Array.isArray(data.starters) || !Array.isArray(data.substitutes)) return false
  const ids = [...data.starters, ...data.substitutes]
  return ids.every((id) => (typeof id === 'string' && id !== '') || (typeof id === 'number' && Number.isFinite(id)))
    && new Set(ids.map(String)).size === ids.length
}
