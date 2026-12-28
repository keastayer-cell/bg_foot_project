<template>
  <section id="tours-content" class="tours-workspace" :class="{ 'wide-view': seasonViewMode !== 'table' }" tabindex="-1" aria-label="Туры и таблица сезона">
    <div class="competition-line">
      <h1 class="sr-only">Туры и таблица сезона</h1>
      <div class="context-fields context-desktop">
        <label><span class="sr-only">Сезон</span><select v-model="selectedSeasonId" aria-label="Сезон" :disabled="loadingSeasons || loadingSeasonData || !seasons.length"><option v-if="!seasons.length" value="">{{ loadingSeasons ? 'Загрузка…' : 'Сезоны не найдены' }}</option><option v-for="season in seasons" :key="season.id" :value="String(season.id)">{{ season.name }}{{ season.status === 'CLOSED' ? ' · Архив' : '' }}</option></select></label>
        <label><span class="sr-only">Турнир</span><select v-model="selectedCompetitionId" aria-label="Турнир" :disabled="loadingSeasons || loadingSeasonData || !competitions.length"><option v-if="!competitions.length" value="">{{ loadingSeasons || loadingSeasonData ? 'Загрузка…' : 'Турниры не найдены' }}</option><option v-for="competition in competitions" :key="competition.id" :value="String(competition.id)">{{ competitionLabel(competition) }}</option></select></label>
      </div>
      <details class="context-mobile"><summary><span><strong>{{ selectedCompetition?.name || 'Турнир' }}</strong><small>{{ selectedSeason?.name || 'Сезон' }}</small></span><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 9 6 6 6-6" /></svg></summary><div class="context-fields"><label>Сезон<select v-model="selectedSeasonId" :disabled="loadingSeasons || loadingSeasonData || !seasons.length"><option v-if="!seasons.length" value="">Сезоны не найдены</option><option v-for="season in seasons" :key="season.id" :value="String(season.id)">{{ season.name }}{{ season.status === 'CLOSED' ? ' · Архив' : '' }}</option></select></label><label>Турнир<select v-model="selectedCompetitionId" :disabled="loadingSeasons || loadingSeasonData || !competitions.length"><option v-if="!competitions.length" value="">Турниры не найдены</option><option v-for="competition in competitions" :key="competition.id" :value="String(competition.id)">{{ competitionLabel(competition) }}</option></select></label></div></details>
      <details v-if="selectedCompetition?.type === 'CHAMPIONSHIP' && loadedCompetitionId === selectedCompetitionId && !loadingSeasonData" class="season-details"><summary>О сезоне</summary><dl><div><dt>Кругов</dt><dd>{{ selectedSeason.roundsCount }}</dd></div><div><dt>Команд в сезоне</dt><dd>{{ seasonTeams.length }}</dd></div><div><dt>Туров в регулярке</dt><dd>{{ selectedSeason.regularToursCount }}</dd></div><div><dt>Плей-офф</dt><dd>{{ playoffLabel }}</dd></div></dl></details>
    </div>
    <p v-if="pageError" class="workspace-error" role="alert">{{ pageError }}</p>
    <p v-if="loadingSeasons || loadingSeasonData" class="workspace-loading" role="status">Загрузка данных сезона…</p>
    <section v-else-if="selectedCompetition?.type === 'CUP'" class="cup-region"><CupCompetitionView :competition="selectedCompetition" :stats="competitionStats" /></section>
    <template v-else-if="selectedCompetition?.type === 'CHAMPIONSHIP'">

      <SportsLayout :variant="variant" :panel="panel">
        <template #navigation>
          <div class="tribune-tabs" role="group" aria-label="Раздел чемпионата">
            <button type="button" :aria-pressed="panel === 'matches'" @click="selectPanel('matches')">
              Матчи
            </button>
            <button type="button" :aria-pressed="panel !== 'matches'" @click="selectPanel('table')">
              Таблица
            </button>
          </div>
        </template>
        <template #standings="{ compact }">
          <section id="season-table" class="standings-region" @contextmenu="vkStandingsMenu?.openContext($event)" tabindex="-1" aria-labelledby="standings-heading">
            <header class="region-heading" :class="{ 'vk-standings-heading': seasonViewMode === 'table' && seasonStandings.length }"><h2 id="standings-heading">{{ mainPanelTitle }}</h2><time v-if="standingsConfig?.lastCalculatedAt" class="calculated-at">Обновлено: {{ formatMatchDateTime(standingsConfig.lastCalculatedAt, timeZone) }}{{ tribune ? ' МСК' : '' }}</time>
              <VkShareMenu
                v-if="seasonViewMode === 'table' && seasonStandings.length"
                ref="vkStandingsMenu"
                type="standings"
                :data="vkStandingsData"
                :filename="'table-' + (selectedCompetition?.name || '') + '-' + (selectedSeason?.name || '')"
                label="Турнирная таблица"
              />
            </header>
            <nav class="view-navigation" aria-label="Представление спортивных данных">
              <div role="group" aria-label="Турнирная таблица">
                <button type="button" :aria-pressed="seasonViewMode === 'table'" @click="seasonViewMode = 'table'">
                  {{ compact ? 'Общая' : 'Таблица' }}
                </button>
                <button type="button" :aria-pressed="seasonViewMode === 'matrix'" @click="seasonViewMode = 'matrix'">
                  Шахматка
                </button>
                <button type="button" :aria-pressed="seasonViewMode === 'playoff'" :disabled="!selectedSeason?.playoffEnabled" @click="seasonViewMode = 'playoff'">
                  Сетка
                </button>
              </div>
              <button v-if="seasonViewMode !== 'playoff' && sidePanelMode !== 'stats'" class="statistics-toggle" type="button" @click="toggleStatistics(compact)">
                Статистика
              </button>
            </nav>
            <Standings
              v-if="seasonViewMode === 'table' && seasonStandings.length"
              :standings="seasonStandings"
              :tours="formattedTours"
              :playoff-places="selectedSeason?.playoffEnabled ? selectedSeason.playoffTeamCount : 0"
              :highlighted-teams="highlightedTeams"
              :season-id="selectedSeasonId"
              :variant="variant"
            />
            <Matrix v-else-if="seasonViewMode === 'matrix' && matrixTeams.length" :teams="matrixTeams" :rows="matrixRows" :season-id="selectedSeasonId" />
            <template v-else-if="seasonViewMode === 'playoff' && selectedSeason?.playoffEnabled && playoffBracketColumns.length">
              <PlayoffPenalties :key="selectedSeasonId" :season-id="selectedSeasonId" :ties="playoffBracket?.ties" @saved="loadSeasonData(selectedSeasonId)" />
              <SeasonPlayoffBracket :left-columns="playoffLeftColumns" :right-columns="playoffRightColumns" :center-cards="playoffCenterCards" :season-id="selectedSeasonId" />
            </template>
            <p v-else-if="!loadingSeasonData" class="empty-text">{{ seasonViewMode === 'table' ? 'Подтвержденных матчей в опубликованных турах пока нет.' : seasonViewMode === 'matrix' ? 'В выбранном сезоне пока нет данных для шахматки.' : 'Сетка плей-офф пока не заполнена матчами, но формат сезона уже учтен.' }}</p>
          </section>
        </template>
        <template #matches="{ compact }">
          <section v-if="seasonViewMode === 'table' && sidePanelMode === 'tours'" class="matches-region" aria-labelledby="tours-heading" @contextmenu="vkTourMenu?.openContext($event)">
            <div class="round-top" :class="{ 'short-round': tribune && selectedTour?.name?.length <= 6 }">
              <header class="tour-region-heading">
                <h2 id="tours-heading" :class="{ 'sr-only': tribune && selectedTour }">Туры сезона</h2>
                <div v-if="selectedTour" class="tour-controls">
                  <button type="button" aria-label="Предыдущий тур" :disabled="!hasPreviousTour" @click="selectRelativeTour(-1)">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m14 6-6 6 6 6" /></svg>
                  </button>
                  <label>
                    <span v-if="tribune" class="round-name" aria-hidden="true">
                      {{ selectedTour.name }}
                      <svg viewBox="0 0 24 24"><path d="m6 9 6 6 6-6" /></svg>
                    </span>
                    <span class="sr-only">Выбрать тур</span>
                    <select v-model="selectedTourId" aria-label="Выбрать тур">
                      <option v-for="tour in formattedTours" :key="tour.id" :value="String(tour.id)">{{ tourOptionLabel(tour) }}</option>
                    </select>
                  </label>
                  <button type="button" aria-label="Следующий тур" :disabled="!hasNextTour" @click="selectRelativeTour(1)">
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m10 6 6 6-6 6" /></svg>
                  </button>
                </div>
              </header>
              <div v-if="selectedTour" class="round-info vk-round-info">
                <details class="tour-context">
                  <summary>
                    <strong v-if="!tribune">{{ selectedTour.name }}</strong>
                    <span class="tour-state">{{ tourStateLabel(selectedTour) }}</span>
                    <span v-if="compact">Сыграно {{ completedMatchesCount(selectedTour) }}/{{ selectedTour.matchesCount }}</span>
                    <span v-else-if="tribune">Сыграно {{ completedMatchesCount(selectedTour) }} из {{ selectedTour.matchesCount }}</span>
                    <span v-else>{{ completedMatchesCount(selectedTour) }}/{{ selectedTour.matchesCount }} матчей завершено</span>
                    <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 9 6 6 6-6" /></svg>
                  </summary>
                  <p>{{ selectedTourPosition }} · {{ stageLabel(selectedTour) }} · {{ tourDateLabel(selectedTour) }}</p>
                </details>
                <VkShareMenu
                  ref="vkTourMenu"
                  type="tour"
                  :data="vkTourData"
                  :filename="(selectedTour.name || 'tour') + '-' + (selectedCompetition?.name || '') + '-' + (selectedSeason?.name || '')"
                  :label="selectedTour.name || 'Тур'"
                />
              </div>
            </div>
            <MatchDays
              v-if="tribune && selectedTour?.matches.length"
              :key="selectedTour.id"
              :matches="selectedTour.matches"
              :logos="teamLogos"
              :target="comparison ? previewTarget : matchTarget"
              :score-label="matchScoreLabel"
              :status-label="matchStatusLabel"
              @highlight="highlightedMatch = $event"
            />
            <component :is="comparisonMatches" v-else-if="comparisonMatches && selectedTour?.matches.length" :matches="selectedTour.matches" :variant="variant" :target="matchTarget" :date-time="tourDateTime" :score-label="matchScoreLabel" :status-label="matchStatusLabel" />
            <p v-else-if="!loadingSeasonData" class="empty-text">{{ selectedTour ? 'В этом туре пока нет назначенных матчей.' : 'Для выбранного сезона пока нет туров с назначенными матчами.' }}</p>
          </section>
          <section v-else-if="seasonViewMode !== 'playoff' && sidePanelMode === 'stats'" class="statistics-region" aria-label="Статистика игроков сезона">
            <button type="button" class="statistics-return" @click="toggleStatistics(compact)">{{ compact ? 'Назад' : 'Туры' }}</button>
            <PlayerStats v-model:mode="statsMode" :rows="topStatsRows" :empty-text="statsEmptyText" :loading="loadingSeasonData" />
          </section>
        </template>
      </SportsLayout>
    </template>
  </section>
</template>
<script setup>
import { computed, inject, nextTick, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useTours } from './useTours'
import { useTourSelection } from './useTourSelection'
import SportsLayout from './SportsLayout.vue'
import VkShareMenu from '../components/VkShareMenu.vue'
import Standings from './Standings.vue'
import MatchDays from './MatchDays.vue'
import Matrix from './Matrix.vue'
import PlayerStats from './PlayerStats.vue'
import PlayoffPenalties from '../components/tours/PlayoffPenalties.vue'
import SeasonPlayoffBracket from '../components/tours/SeasonPlayoffBracket.vue'
import CupCompetitionView from '../components/tours/CupCompetitionView.vue'

const comparisonMatches = inject('comparisonMatches', null)
const variant = inject('leagueVariant')
const { playoffBracket, loadSeasonData, selectedSeasonId, selectedCompetitionId, requestedTourId, seasons, seasonTeams, seasonStandings, standingsConfig, competitions, competitionStats, seasonViewMode, sidePanelMode, statsMode, loadingSeasons, loadingSeasonData, pageError, loadedCompetitionId, topStatsRows, statsEmptyText, selectedSeason, selectedCompetition, matrixRows, matrixTeams, playoffBracketColumns, playoffCenterCards, playoffLeftColumns, playoffRightColumns, mainPanelTitle, playoffLabel, formattedTours, openStatsPanel, formatMatchDateTime } = useTours()
const tribune = computed(() => variant.value === '4')
const timeZone = computed(() => tribune.value ? 'Europe/Moscow' : undefined)
const tourProps = reactive({ tours: formattedTours, selectedSeason, initialTourId: requestedTourId, timeZone })
const { selectedTourId, selectedTour, selectedTourPosition, hasPreviousTour, hasNextTour, selectRelativeTour, tourOptionLabel, stageLabel, tourStateLabel, tourDateLabel, completedMatchesCount, matchTarget, formatMatchDateTime: tourDateTime, matchScoreLabel, matchStatusLabel } = useTourSelection(tourProps)

const route = useRoute()
const router = useRouter()
const comparison = inject('designComparison', false)
watch(selectedTourId, (id, previous) => {
  if (!tribune.value || !id || !previous || route.name !== 'tours') return
  // Keep the original tour entry in sync for the browser Back button.
  const query = { ...route.query }
  if (comparison || 'tour' in query) query.tour = id
  void router.replace({ path: route.path, query, force: true, state: { tourId: id } })
})

function previewTarget(match) {
  const target = matchTarget(match)
  return { ...target, query: { tour: target.state.tourId, from: 'tours' } }
}

const vkStandingsMenu = ref(null)
const vkTourMenu = ref(null)
const teamLogos = computed(() => new Map(seasonStandings.value.map(row => [row.teamId, row.teamLogoDataUrl])))
const vkStandingsData = computed(() => ({
  competition: selectedCompetition.value?.name || '',
  season: selectedSeason.value?.name || '',
  standings: seasonStandings.value,
  playoffPlaces: selectedSeason.value?.playoffEnabled ? selectedSeason.value.playoffTeamCount : 0,
}))
const vkTourData = computed(() => ({
  competition: selectedCompetition.value?.name || '',
  season: selectedSeason.value?.name || '',
  tour: selectedTour.value,
  logos: teamLogos.value,
}))
const highlightedMatch = ref(null)
const highlightedTeams = computed(() => {
  const match = highlightedMatch.value
  return match ? [match.homeTeamId, match.awayTeamId] : []
})

function competitionLabel(competition) {
  const type = competition.type === 'CUP' ? 'Кубок' : 'Чемпионат'
  if (tribune.value && type === competition.name) return type
  return `${type} · ${competition.name}`
}

const selectedPanel = ref('matches')
const panel = computed(() => {
  if (seasonViewMode.value !== 'table') return 'table'
  if (sidePanelMode.value === 'stats') return 'stats'
  return selectedPanel.value
})

function selectPanel(value) {
  sidePanelMode.value = 'tours'
  seasonViewMode.value = 'table'
  selectedPanel.value = value
}

watch(seasonViewMode, mode => {
  if (mode !== 'table') selectedPanel.value = 'table'
}, { immediate: true })

async function toggleStatistics(compact) {
  if (compact) selectedPanel.value = 'table'
  openStatsPanel()
  await nextTick()
  if (compact) {
    const selector = sidePanelMode.value === 'stats' ? '.statistics-return' : '.statistics-toggle'
    document.querySelector(selector)?.focus({ preventScroll: true })
    return
  }
  const region = document.querySelector(`#tours-content ${sidePanelMode.value === 'stats' ? '.statistics-region' : '.matches-region'}`)
  if (!region) return
  const target = region.querySelector(sidePanelMode.value === 'stats' ? '.statistics-return' : 'select')
  region.scrollIntoView({ block: 'start', behavior: 'instant' })
  target?.focus({ preventScroll: true })
}
</script>

<style scoped>
@media (max-width: 768px), (hover: none) and (pointer: coarse) {
  .league-site .standings-region .region-heading.vk-standings-heading {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: center;
    column-gap: 12px;
  }
  .vk-standings-heading > h2 { grid-column: 1; grid-row: 1; }
  .vk-standings-heading > .calculated-at { grid-column: 1; grid-row: 2; }
  .vk-standings-heading > :deep(.vk-share) {
    grid-column: 2;
    grid-row: 1 / span 2;
    justify-self: end;
  }
  .vk-round-info {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }
  .vk-round-info > .tour-context { flex: 1; min-width: 0; }
  @media (max-width: 1000px) {
    .league-site.variant-4 .short-round {
      grid-template-columns: minmax(0, 1fr) 44px 44px;
    }
    .league-site.variant-4 .short-round .tour-controls > label {
      grid-area: 1 / 1;
    }
    .league-site.variant-4 .short-round .tour-controls > button:first-of-type {
      grid-area: 1 / 2;
    }
    .league-site.variant-4 .short-round .tour-controls > button:last-of-type {
      grid-area: 1 / 3;
    }
    .league-site.variant-4 .short-round .vk-round-info {
      grid-area: 2 / 1 / 3 / -1;
      justify-self: stretch;
      padding-top: 4px;
    }
    .league-site.variant-4 .short-round .vk-round-info .tour-context summary {
      display: flex;
      flex-wrap: wrap;
      padding-inline: 0;
    }
    .league-site.variant-4 .short-round .vk-round-info .tour-state::after {
      content: '·';
      margin-left: 10px;
    }
  }
}
</style>
