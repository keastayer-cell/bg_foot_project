<template>
  <div class="table-scroll">
  <table class="league-table" :class="`table-design-${variant}`">
    <caption class="sr-only">Таблица сезона</caption>
    <colgroup>
      <col class="col-rank" />
      <col class="col-team" />
      <col v-for="column in columns" :key="column.key" class="col-number" :class="{ 'extra-stat': column.extra }" />
    </colgroup>
    <thead>
      <tr>
        <th scope="col"><abbr title="Место">№</abbr></th>
        <th scope="col">Команда<span v-if="hasForm" class="form-heading"> · форма</span></th>
        <th v-for="column in columns" :key="column.key" scope="col" :class="{ 'extra-stat': column.extra }">
          <abbr :title="column.title">{{ column.label }}</abbr>
        </th>
      </tr>
    </thead>
    <tbody>
      <tr
        v-for="row in standings"
        :key="row.teamId"
        :class="{
          'paired-team': highlightedTeams.includes(row.teamId),
          'playoff-zone': row.position <= cutoff,
          'playoff-cutoff': row.position === cutoff && cutoff < standings.length,
        }"
      >
        <td class="rank">
          <span>{{ row.position }}</span>
          <span v-if="row.position <= cutoff" class="sr-only"> в зоне плей-офф</span>
        </td>
        <th scope="row">
          <RouterLink :aria-label="tribune ? row.teamName : undefined" :to="teamProfileLocation({ id: row.teamId, name: row.teamName }, { seasonId })">
            <TeamMark v-if="tribune" :id="row.teamId" :name="row.teamName" :logo="row.teamLogoDataUrl" />
            <span class="standing-team">
              {{ row.teamName }}
              <span v-if="tribune && form.get(String(row.teamId))?.length" class="team-form">
                <span
                  v-for="result in form.get(String(row.teamId))"
                  :key="result.id"
                  :data-result="result.code"
                  :title="result.title"
                >
                  {{ result.code }}
                </span>
              </span>
            </span>
          </RouterLink>
          <div v-if="tribune && showDetails" class="team-record">
            <span v-for="column in extraColumns" :key="column.key">{{ column.label }} {{ row[column.key] }}</span>
          </div>
          <span v-if="tribune && form.get(String(row.teamId))?.length" class="sr-only">
            Последние матчи: {{ form.get(String(row.teamId)).map(result => result.title).join('. ') }}
          </span>
        </th>
        <td
          v-for="column in columns"
          :key="column.key"
          :class="{ 'extra-stat': column.extra, points: column.key === 'points' }"
        >
          <strong v-if="column.key === 'points'">{{ row.points }}</strong>
          <template v-else-if="column.key === 'goalDifference'">{{ signedDifference(row.goalDifference) }}</template>
          <template v-else>{{ row[column.key] }}</template>
        </td>
      </tr>
    </tbody>
  </table>
  </div>
  <div v-if="cutoff || hasForm" class="standings-key">
    <span v-if="cutoff" class="playoff-key">Зона плей-офф · 1–{{ cutoff }}</span>
    <span v-if="hasForm">Последние 5 игр · справа самая свежая</span>
  </div>
  <button
    v-if="tribune"
    type="button"
    class="toggle-record"
    :aria-expanded="showDetails"
    @click="showDetails = !showDetails"
  >
    {{ showDetails ? 'Скрыть дополнительные показатели' : 'Показать все показатели' }}
  </button>
</template>

<script setup>
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import TeamMark from './TeamMark.vue'
import { buildTeamForm } from './teamForm'
import { teamProfileLocation } from '../utils/publicUrls'

const props = defineProps({
  highlightedTeams: { type: Array, default: () => [] },
  standings: { type: Array, required: true },
  tours: { type: Array, required: true },
  playoffPlaces: { type: Number, default: 0 },
  seasonId: { type: [String, Number], required: true },
  variant: { type: String, required: true },
})
const tribune = computed(() => props.variant === '4')
const showDetails = ref(false)
const cutoff = computed(() => {
  const count = props.playoffPlaces
  return tribune.value && count >= 2 && count <= props.standings.length ? count : 0
})
const form = computed(() => buildTeamForm(props.tours, props.standings))
const hasForm = computed(() => tribune.value && Array.from(form.value.values()).some(results => results.length))
const outcomes = [
  { key: 'wins', label: 'В', title: 'Победы', extra: true },
  { key: 'draws', label: 'Н', title: 'Ничьи', extra: true },
  { key: 'losses', label: 'П', title: 'Поражения', extra: true },
]
// Older season overview responses omit the three outcome counts.
const hasOutcomes = computed(() => tribune.value && props.standings.every(row =>
  outcomes.every(column => Number.isInteger(row[column.key])),
))
const extraColumns = computed(() => [
  ...(hasOutcomes.value ? outcomes : []),
  { key: 'goalsFor', label: 'ЗМ', title: 'Забитые мячи', extra: true },
  { key: 'goalsAgainst', label: 'ПМ', title: 'Пропущенные мячи', extra: true },
])
const columns = computed(() => [
  { key: 'matchesPlayed', label: 'И', title: 'Сыграно игр' },
  ...extraColumns.value,
  { key: 'goalDifference', label: 'РМ', title: 'Разница мячей' },
  { key: 'points', label: 'О', title: 'Очки' },
])

function signedDifference(value) {
  const difference = Number(value || 0)
  return difference > 0 ? `+${difference}` : String(difference)
}
</script>
