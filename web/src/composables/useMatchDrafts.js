import { computed, ref, watch } from 'vue'
import {
  clearMatchDraft, loadMatchDraft, saveMatchDraft, matchDraftKey,
  protocolDraftData, isValidProtocolDraft, isValidRosterDraft, PROTOCOL_STAT_FIELDS,
} from '../utils/matchDraftStorage'

const serialize = (value) => JSON.stringify(value)

export function useMatchDrafts({
  match, user, hasRole, protocolDraft, showProtocolEditor, correctingResult,
  canEditLineup, activeLineupForModal, selectedStarterPlayerIds, selectedSubstitutePlayerIds,
}) {
  const pendingProtocolDraft = ref(null)
  const pendingRosterDrafts = ref({})
  let protocolSession = null
  let rosterSession = null
  let suspended = false

  const userId = computed(() => user?.value?.userId ?? user?.value?.id ?? null)

  function protocolScope() {
    if (!match.value?.id || !user?.value || !showProtocolEditor.value) return null
    const role = hasRole('SUPER_ADMIN') ? 'SUPER_ADMIN' : hasRole('REFEREE') ? 'REFEREE' : null
    if (!role) return null
    return {
      matchId: match.value.id,
      kind: correctingResult.value ? 'protocol-correction' : 'protocol',
      role,
      userId: userId.value,
    }
  }

  function rosterScope(teamId) {
    if (!match.value?.id || !user?.value || teamId === null || teamId === undefined || !canEditLineup(teamId)) return null
    return {
      matchId: match.value.id,
      kind: 'roster',
      role: hasRole('SUPER_ADMIN') ? 'SUPER_ADMIN' : 'TEAM_REP',
      teamId,
      userId: userId.value,
    }
  }

  function rosterData() {
    return {
      starters: selectedStarterPlayerIds.value.map(String),
      substitutes: selectedSubstitutePlayerIds.value.map(String),
    }
  }

  function setPendingRoster(teamId, draft) {
    const next = { ...pendingRosterDrafts.value }
    if (draft) next[String(teamId)] = draft
    else delete next[String(teamId)]
    pendingRosterDrafts.value = next
  }

  function initProtocolDraft() {
    const scope = protocolScope()
    protocolSession = null
    pendingProtocolDraft.value = null
    if (!scope) return
    const baseline = serialize(protocolDraftData(protocolDraft.value))
    protocolSession = { scope, key: matchDraftKey(scope), baseline, last: baseline }
    const saved = loadMatchDraft(scope, { validate: isValidProtocolDraft })
    if (saved) {
      if (serialize(saved.data) === baseline) clearMatchDraft(scope)
      else pendingProtocolDraft.value = saved
    }
  }

  function initRosterDrafts() {
    pendingRosterDrafts.value = {}
    const next = {}
    for (const lineup of [match.value?.homeLineup, match.value?.awayLineup].filter(Boolean)) {
      const scope = rosterScope(lineup.teamId)
      if (!scope) continue
      const saved = loadMatchDraft(scope, { validate: isValidRosterDraft })
      if (saved) next[String(lineup.teamId)] = saved
    }
    pendingRosterDrafts.value = next
  }

  function persist(session, data, pending, dismissPending) {
    const current = serialize(data)
    if (current === session.last) return
    session.last = current
    if (pending) dismissPending()
    if (current === session.baseline) {
      clearMatchDraft(session.scope)
    } else {
      saveMatchDraft(session.scope, data, { base: session.baseline })
    }
  }

  function trackProtocol() {
    if (suspended || !protocolSession) return
    if (matchDraftKey(protocolScope() || {}) !== protocolSession.key) return
    persist(protocolSession, protocolDraftData(protocolDraft.value), pendingProtocolDraft.value, () => {
      pendingProtocolDraft.value = null
    })
  }

  function trackRoster() {
    if (suspended || !rosterSession) return
    const teamId = String(rosterSession.scope.teamId)
    persist(rosterSession, rosterData(), pendingRosterDrafts.value[teamId], () => {
      setPendingRoster(teamId, null)
    })
  }

  watch(protocolDraft, trackProtocol, { deep: true, flush: 'sync' })
  watch([selectedStarterPlayerIds, selectedSubstitutePlayerIds], trackRoster, { deep: true, flush: 'sync' })

  const protocolContext = computed(() => matchDraftKey(protocolScope() || {}))
  watch(protocolContext, () => {
    if (!suspended) initProtocolDraft()
  }, { flush: 'sync' })

  const rosterContext = computed(() => serialize(
    [match.value?.homeLineup, match.value?.awayLineup].filter(Boolean)
      .map((lineup) => matchDraftKey(rosterScope(lineup.teamId) || {})),
  ))
  watch(rosterContext, () => {
    if (!suspended) initRosterDrafts()
  }, { flush: 'sync' })

  function beginServerSync() {
    suspended = true
  }

  function endServerSync() {
    suspended = false
    initProtocolDraft()
    if (!rosterSession) initRosterDrafts()
  }

  function restoreProtocolDraft() {
    const saved = pendingProtocolDraft.value
    if (!saved || !protocolSession) return
    const data = saved.data
    const current = protocolDraft.value
    const byPlayer = new Map(data.playerStats.map((item) => [String(item.teamId) + ':' + String(item.playerId), item]))
    const playerStats = current.playerStats.map((player) => {
      const previous = byPlayer.get(String(player.teamId) + ':' + String(player.playerId))
      if (!previous) return { ...player }
      const next = { ...player }
      for (const field of PROTOCOL_STAT_FIELDS) next[field] = previous[field]
      return next
    })
    const next = { ...current, ...data, playerStats }
    if (next.bestPlayerId !== null && next.bestPlayerId !== undefined && next.bestPlayerId !== '') {
      const exists = [match.value?.homeLineup, match.value?.awayLineup]
        .some((lineup) => lineup?.players?.some((player) => String(player.playerId) === String(next.bestPlayerId)))
      if (!exists) next.bestPlayerId = null
    }
    pendingProtocolDraft.value = null
    protocolDraft.value = next
    trackProtocol()
  }

  function clearProtocolDraft() {
    const scope = protocolSession?.scope || protocolScope()
    if (scope) clearMatchDraft(scope)
    pendingProtocolDraft.value = null
  }

  function discardProtocolDraft() {
    clearProtocolDraft()
    if (protocolSession) protocolSession.last = serialize(protocolDraftData(protocolDraft.value))
  }

  function openRosterDraft(teamId) {
    rosterSession = null
    const scope = rosterScope(teamId)
    if (!scope) return
    const baseline = serialize(rosterData())
    rosterSession = { scope, baseline, last: baseline }
    const saved = loadMatchDraft(scope, { validate: isValidRosterDraft })
    setPendingRoster(teamId, saved)
  }

  function closeRosterDraft() {
    rosterSession = null
    initRosterDrafts()
  }

  function restoreRosterDraft() {
    const lineup = activeLineupForModal.value
    if (!lineup || !rosterSession) return
    const teamId = String(lineup.teamId)
    const saved = pendingRosterDrafts.value[teamId]
    if (!saved) return
    const eligible = new Set(
      [...(lineup.players || []), ...(lineup.availablePlayers || [])]
        .filter((player) => !player.suspended)
        .map((player) => String(player.playerId)),
    )
    const starters = saved.data.starters.map(String).filter((id) => eligible.has(id))
    const substitutes = saved.data.substitutes.map(String).filter((id) => eligible.has(id))
    setPendingRoster(teamId, null)
    rosterSession.last = null
    selectedStarterPlayerIds.value = starters
    selectedSubstitutePlayerIds.value = substitutes
    trackRoster()
    return saved.data.starters.length + saved.data.substitutes.length - starters.length - substitutes.length
  }

  function discardRosterDraft(teamId) {
    const scope = rosterScope(teamId)
    if (scope) clearMatchDraft(scope)
    setPendingRoster(teamId, null)
    if (rosterSession && String(rosterSession.scope.teamId) === String(teamId)) {
      rosterSession.last = serialize(rosterData())
    }
  }

  function rosterSaved(scope) {
    if (!scope) return
    clearMatchDraft(scope)
    setPendingRoster(scope.teamId, null)
    if (rosterSession && matchDraftKey(rosterSession.scope) === matchDraftKey(scope)) {
      rosterSession = null
    }
  }

  return {
    pendingProtocolDraft,
    pendingRosterDrafts,
    beginServerSync,
    endServerSync,
    restoreProtocolDraft,
    discardProtocolDraft,
    clearProtocolDraft,
    openRosterDraft,
    closeRosterDraft,
    restoreRosterDraft,
    discardRosterDraft,
    rosterScope,
    rosterSaved,
    initRosterDrafts,
  }
}
