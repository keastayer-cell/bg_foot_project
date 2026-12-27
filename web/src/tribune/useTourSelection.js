import { computed, ref, watch } from 'vue'
import { matchPageLocation } from '../utils/publicUrls'

// Selection, completion and date rules copied verbatim from SeasonToursCard.
export function useTourSelection(props) {
  const selectedTourId = ref('')
  
  const selectedTourIndex = computed(() => {
    return props.tours.findIndex((tour) => String(tour.id) === String(selectedTourId.value))
  })
  
  const selectedTour = computed(() => {
    return selectedTourIndex.value >= 0 ? props.tours[selectedTourIndex.value] : null
  })
  
  const selectedTourPosition = computed(() => {
    if (selectedTourIndex.value < 0) return '—'
    return `${selectedTourIndex.value + 1} из ${props.tours.length}`
  })
  
  const hasPreviousTour = computed(() => selectedTourIndex.value > 0)
  const hasNextTour = computed(() => {
    return selectedTourIndex.value >= 0 && selectedTourIndex.value < props.tours.length - 1
  })
  
  watch(
    () => [props.tours, props.initialTourId],
    () => {
      if (!props.tours.length) {
        selectedTourId.value = ''
        return
      }
  
      const currentExists = props.tours.some(
        (tour) => String(tour.id) === String(selectedTourId.value),
      )
      if (currentExists) return
  
      const requestedTour = props.tours.find(
        (tour) => String(tour.id) === String(props.initialTourId),
      )
      selectedTourId.value = String(requestedTour?.id || relevantTour(props.tours).id)
    },
    { immediate: true, deep: true },
  )
  
  function relevantTour(tours) {
    const now = Date.now()
    const upcoming = tours
      .filter((tour) => !isTourComplete(tour))
      .map((tour) => ({ tour, timestamp: tourTimestamp(tour) }))
      .sort((left, right) => {
        const leftDistance = left.timestamp >= now ? left.timestamp - now : Number.MAX_SAFE_INTEGER
        const rightDistance = right.timestamp >= now ? right.timestamp - now : Number.MAX_SAFE_INTEGER
        return leftDistance - rightDistance
      })
  
    return upcoming[0]?.tour || tours[tours.length - 1]
  }
  
  function selectRelativeTour(direction) {
    const nextTour = props.tours[selectedTourIndex.value + direction]
    if (nextTour) selectedTourId.value = String(nextTour.id)
  }
  
  function tourOptionLabel(tour) {
    return `${tour.name} · ${tourDateShortLabel(tour)}`
  }
  
  function stageLabel(tour) {
    if (String(tour.stageType || '').toUpperCase() === 'PLAYOFF') return 'Стадия плей-офф'
    if (tour.roundNumber) return `Регулярный этап, тур ${tour.roundNumber}`
    return 'Регулярный этап'
  }
  
  
  function tourStateLabel(tour) {
    if (isTourComplete(tour)) return 'Завершён'
    if (tour.matches?.some((match) => match.status === 'LIVE')) return 'Идёт сейчас'
    return 'Предстоящий'
  }
  
  
  function tourDateLabel(tour) {
    const firstMatch = Array.isArray(tour.matches) && tour.matches.length ? tour.matches[0] : null
    if (!firstMatch?.kickoffAt) return 'дата будет назначена позже'
    return `дата ${formatDateOnly(firstMatch.kickoffAt)}`
  }
  
  function tourDateShortLabel(tour) {
    const firstMatch = Array.isArray(tour.matches) && tour.matches.length ? tour.matches[0] : null
    return firstMatch?.kickoffAt ? formatDateOnly(firstMatch.kickoffAt) : 'без даты'
  }
  
  function tourTimestamp(tour) {
    const timestamps = (tour.matches || [])
      .map((match) => new Date(match.kickoffAt || 0).getTime())
      .filter((value) => Number.isFinite(value) && value > 0)
    return timestamps.length ? Math.min(...timestamps) : Number.MAX_SAFE_INTEGER
  }
  
  function isMatchComplete(match) {
    return ['VERIFIED', 'FINISHED'].includes(String(match?.status || '').toUpperCase())
  }
  
  function completedMatchesCount(tour) {
    return (tour.matches || []).filter(isMatchComplete).length
  }
  
  function isTourComplete(tour) {
    return Boolean(tour.matches?.length) && completedMatchesCount(tour) === tour.matches.length
  }
  
  function matchTarget(match) {
    return matchPageLocation(match.id, {
      returnContext: 'tours',
      ...(props.selectedSeason?.id ? { seasonId: String(props.selectedSeason.id) } : {}),
      tourId: String(selectedTour.value?.id || ''),
    })
  }
  
  function formatDateOnly(value) {
    const date = new Date(value)
    if (Number.isNaN(date.getTime())) return '—'
    return new Intl.DateTimeFormat('ru-RU', {
      timeZone: props.timeZone,
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
    }).format(date)
  }
  
  function formatMatchDateTime(value) {
    if (!value) return 'Дата не указана'
    const date = new Date(value)
    if (Number.isNaN(date.getTime())) return 'Дата не указана'
    return new Intl.DateTimeFormat('ru-RU', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    }).format(date)
  }
  
  function matchScoreLabel(match) {
    if (Number.isInteger(match.homeScore) && Number.isInteger(match.awayScore)) {
      return `${match.homeScore} : ${match.awayScore}`
    }
    return '— : —'
  }
  
  function matchStatusLabel(status) {
    if (status === 'LIVE') return 'Матч идет'
    if (status === 'FINISHED') return 'Матч завершен'
    if (status === 'VERIFIED') return 'Протокол подтвержден'
    if (status === 'LINEUPS_SUBMITTED') return 'Заявки поданы'
    return 'Матч запланирован'
  }
  return { selectedTourId, selectedTourIndex, selectedTour, selectedTourPosition, hasPreviousTour, hasNextTour, selectRelativeTour, tourOptionLabel, stageLabel, tourStateLabel, tourDateLabel, completedMatchesCount, matchTarget, formatMatchDateTime, matchScoreLabel, matchStatusLabel }
}
