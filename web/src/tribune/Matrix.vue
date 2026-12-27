<template>
  <div class="matrix-scroll" tabindex="0" role="region" aria-label="Шахматка результатов. На узком экране доступна горизонтальная прокрутка">
    <table class="result-matrix">
      <thead><tr><th scope="col" class="matrix-name">Команда</th><th v-for="team in teams" :key="team.id" scope="col" :title="team.name">{{ team.positionLabel }}</th><th scope="col">И</th><th scope="col">В</th><th scope="col">Н</th><th scope="col">П</th><th scope="col">М</th><th scope="col">О</th></tr></thead>
      <tbody><tr v-for="row in rows" :key="row.team.id"><th scope="row" class="matrix-name">{{ row.team.positionLabel }}. {{ row.team.name }}</th><td v-for="cell in row.cells" :key="cell.opponentTeamId" :class="{ 'matrix-self': cell.isSelf }"><span v-if="cell.isSelf">—</span><template v-else-if="cell.results.length"><component :is="result.matchId ? RouterLink : 'span'" v-for="result in cell.results" :key="result.key" :to="result.matchId ? matchPageLocation(result.matchId, { returnContext: 'matrix', seasonId: String(seasonId) }) : undefined" :class="{ 'pending-result': result.pending }">{{ result.label }}</component></template><span v-else>—</span></td><td>{{ row.summary.played }}</td><td>{{ row.summary.wins }}</td><td>{{ row.summary.draws }}</td><td>{{ row.summary.losses }}</td><td>{{ row.summary.goalsFor }}–{{ row.summary.goalsAgainst }}</td><td><strong>{{ row.summary.points }}</strong></td></tr></tbody>
    </table>
  </div>
</template>
<script setup>
import { RouterLink } from 'vue-router'
import { matchPageLocation } from '../utils/publicUrls'
defineProps({ teams: { type: Array, required: true }, rows: { type: Array, required: true }, seasonId: { type: [String, Number], required: true } })
</script>
