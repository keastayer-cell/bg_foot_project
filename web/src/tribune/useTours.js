import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSeasonMatrix } from '../composables/useSeasonMatrix'
import { useSeasonPlayerStats } from '../composables/useSeasonPlayerStats'
import { useSeasonPlayoff } from '../composables/useSeasonPlayoff'
import { useAuth } from '../store/auth'
import { createCatalogApi } from '../api/catalog'
import { createCompetitionsApi } from '../api/competitions'
import { useCompetitionContext } from '../store/competitionContext'

export function useTours() {
  
  const { optionalAuthApiRequest } = useAuth()
  const catalogApi = createCatalogApi(optionalAuthApiRequest)
  const competitionsApi = createCompetitionsApi(optionalAuthApiRequest)
  const route = useRoute()
  const router = useRouter()
  const {
    seasonId: selectedSeasonId,
    competitionId: selectedCompetitionId,
    selectAvailable,
    syncUrl,
  } = useCompetitionContext(route, router)
  const navigationState = window.history.state || {}
  const requestedViewValue = String(navigationState.view || route.query.view || '')
  const requestedView = ['table', 'matrix', 'playoff'].includes(requestedViewValue)
    ? requestedViewValue
    : 'table'
  const requestedSeasonId = String(navigationState.seasonId || route.query.season || '')
  const requestedTourId = String(navigationState.tourId || route.query.tour || new URLSearchParams(location.search).get('tour') || '')
  
  const seasons = ref([])
  const seasonTeams = ref([])
  const seasonTours = ref([])
  const seasonStandings = ref([])
  const seasonPlayerStats = ref([])
  const playoffBracket = ref(null)
  const standingsConfig = ref(null)
  const competitions = ref([])
  const competitionStats = ref([])
  const seasonViewMode = ref(requestedView)
  const sidePanelMode = ref('tours')
  const statsMode = ref('scorers')
  const loadingSeasons = ref(false)
  const loadingSeasonData = ref(false)
  const pageError = ref('')
  const loadedCompetitionId = ref('')
  let initialized = false
  let seasonRequest = 0
  const { topStatsRows, statsEmptyText } = useSeasonPlayerStats(seasonPlayerStats, statsMode)
  
  const selectedSeason = computed(() => {
    return seasons.value.find((item) => String(item.id) === String(selectedSeasonId.value)) || null
  })
  const selectedCompetition = computed(() => competitions.value.find((item) => String(item.id) === selectedCompetitionId.value) || null)
  const { matrixRows, matrixTeams, teamPositionMap } = useSeasonMatrix({
    season: selectedSeason,
    teams: seasonTeams,
    tours: seasonTours,
    standings: seasonStandings,
  })
  const {
    bracketColumns: playoffBracketColumns,
    centerCards: playoffCenterCards,
    leftColumns: playoffLeftColumns,
    rightColumns: playoffRightColumns,
  } = useSeasonPlayoff({
    bracket: playoffBracket,
    season: selectedSeason,
    tours: seasonTours,
    teamPositionMap,
  })
  
  const mainPanelTitle = computed(() => {
    if (seasonViewMode.value === 'matrix') return 'Шахматка сезона'
    if (seasonViewMode.value === 'playoff') return 'Сетка'
    return 'Таблица сезона'
  })
  
  const playoffLabel = computed(() => {
    if (!selectedSeason.value?.playoffEnabled) return 'Нет'
    return `${selectedSeason.value.playoffTeamCount || '—'} команд${selectedSeason.value.thirdPlaceEnabled ? ' · 3 место' : ''}`
  })
  
  const formattedTours = computed(() => {
    return [...seasonTours.value]
      .map((tour) => ({
        ...tour,
        matches: [...(Array.isArray(tour.matches) ? tour.matches : [])].sort((left, right) => {
          const leftTime = new Date(left.kickoffAt || 0).getTime()
          const rightTime = new Date(right.kickoffAt || 0).getTime()
          return leftTime - rightTime || Number(left.id) - Number(right.id)
        }),
      }))
      .map((tour) => ({
        ...tour,
        matchesCount: tour.matches.length,
      }))
      .sort((left, right) => {
        const leftOrder = Number(left.sortOrder || 0)
        const rightOrder = Number(right.sortOrder || 0)
        if (leftOrder !== rightOrder) return leftOrder - rightOrder
  
        const leftRound = Number(left.roundNumber || 0)
        const rightRound = Number(right.roundNumber || 0)
        if (leftRound !== rightRound) return leftRound - rightRound
  
        return Number(left.id) - Number(right.id)
      })
  })
  
  watch(selectedSeason, (season) => {
    if (!season?.playoffEnabled && seasonViewMode.value === 'playoff') {
      seasonViewMode.value = 'table'
    }
  })
  
  watch(selectedSeasonId, async (seasonId) => {
    if (!initialized) return
    syncUrl()
    sidePanelMode.value = 'tours'
    statsMode.value = 'scorers'
    if (!seasonId) {
      seasonTeams.value = []
      seasonTours.value = []
      seasonStandings.value = []
      seasonPlayerStats.value = []
      playoffBracket.value = null
      standingsConfig.value = null
      return
    }
  
    await loadSeasonData(seasonId)
  })
  watch(selectedCompetitionId, async () => {
    syncUrl()
    if (!initialized || loadingSeasonData.value) return
    await loadSeasonData(selectedSeasonId.value)
  })
  
  function resetError() {
    pageError.value = ''
  }
  
  function openStatsPanel() {
    if (seasonViewMode.value === 'matrix') {
      seasonViewMode.value = 'table'
    }
    sidePanelMode.value = sidePanelMode.value === 'stats' ? 'tours' : 'stats'
  }
  
  async function loadSeasons() {
    loadingSeasons.value = true
    resetError()
  
    try {
      const payload = await catalogApi.getSeasons(1)
      seasons.value = Array.isArray(payload)
        ? payload.filter((item) => String(item?.status || '') === 'ACTIVE')
        : []
      if (seasons.value.length) {
        const requestedSeason = seasons.value.find(
          (season) => String(season.id) === requestedSeasonId,
        )
        if (requestedSeason) selectedSeasonId.value = String(requestedSeason.id)
        selectAvailable(seasons.value)
      }
    } catch (error) {
      seasons.value = []
      pageError.value = error.message || 'Не удалось загрузить список сезонов.'
    } finally {
      loadingSeasons.value = false
    }
  }
  
  async function loadSeasonData(seasonId) {
    loadingSeasonData.value = true
    resetError()
  
    try {
      const requestId = ++seasonRequest
      loadedCompetitionId.value = ''
      const competitionsPayload = await competitionsApi.list(seasonId)
      if (requestId !== seasonRequest || String(seasonId) !== selectedSeasonId.value) return
      competitions.value = Array.isArray(competitionsPayload) ? competitionsPayload : []
      if (!competitions.value.length) selectedCompetitionId.value = ''
      selectAvailable(seasons.value, competitions.value)
      const competition = selectedCompetition.value
      if (!competition) throw new Error('В выбранном сезоне нет доступных соревнований.')
      if (competition.type === 'CUP') {
        competitionStats.value = await optionalAuthApiRequest(`/api/seasons/${encodeURIComponent(seasonId)}/competitions/${encodeURIComponent(competition.id)}/player-stats`, { method: 'GET' })
        return
      }
      const [overviewPayload, playerStatsPayload] = await Promise.all([
        catalogApi.getSeasonOverview(seasonId, competition.id),
        catalogApi.getSeasonPlayerStats(seasonId, competition.id),
      ])
      if (requestId !== seasonRequest || String(competition.id) !== selectedCompetitionId.value) return
      loadedCompetitionId.value = String(competition.id)
  
      seasonTeams.value = Array.isArray(overviewPayload?.teams) ? overviewPayload.teams : []
      seasonTours.value = Array.isArray(overviewPayload?.tours) ? overviewPayload.tours : []
      seasonStandings.value = Array.isArray(overviewPayload?.standings) ? overviewPayload.standings : []
      seasonPlayerStats.value = Array.isArray(playerStatsPayload) ? playerStatsPayload : []
      playoffBracket.value = overviewPayload?.playoffBracket || null
      standingsConfig.value = overviewPayload?.standingsConfig || null
    } catch (error) {
      seasonTeams.value = []
      seasonTours.value = []
      seasonStandings.value = []
      seasonPlayerStats.value = []
      playoffBracket.value = null
      standingsConfig.value = null
      loadedCompetitionId.value = ''
      pageError.value = error.message || 'Не удалось загрузить данные выбранного сезона.'
    } finally {
      loadingSeasonData.value = false
    }
  }
  
  function formatMatchDateTime(value, timeZone) {
    if (!value) return 'Дата не указана'
    const date = new Date(value)
    if (Number.isNaN(date.getTime())) return 'Дата не указана'
    return new Intl.DateTimeFormat('ru-RU', {
      timeZone,
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    }).format(date)
  }
  
  
  onMounted(async () => {
    await loadSeasons()
    initialized = true
    if (selectedSeasonId.value) await loadSeasonData(selectedSeasonId.value)
  })
  return { playoffBracket, loadSeasonData, selectedSeasonId, selectedCompetitionId, requestedTourId, seasons, seasonTeams, seasonTours, seasonStandings, seasonPlayerStats, standingsConfig, competitions, competitionStats, seasonViewMode, sidePanelMode, statsMode, loadingSeasons, loadingSeasonData, pageError, loadedCompetitionId, topStatsRows, statsEmptyText, selectedSeason, selectedCompetition, matrixRows, matrixTeams, playoffBracketColumns, playoffCenterCards, playoffLeftColumns, playoffRightColumns, mainPanelTitle, playoffLabel, formattedTours, openStatsPanel, formatMatchDateTime }
}
