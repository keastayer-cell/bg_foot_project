<template>
  <header class="region-heading"><h2>Статистика игроков сезона</h2></header>
  <div class="stats-controls" role="group" aria-label="Статистика игроков"><button type="button" :aria-pressed="mode === 'scorers'" @click="$emit('update:mode', 'scorers')">Бомбардиры</button><button type="button" :aria-pressed="mode === 'discipline'" @click="$emit('update:mode', 'discipline')">Дисциплина</button></div>
  <p class="stats-rule">Учитываются только подтвержденные протоколы опубликованных туров.</p>
  <table v-if="rows.length" class="player-statistics"><thead><tr><th scope="col">№</th><th scope="col">Игрок</th><th scope="col">Команда</th><th scope="col">{{ mode === 'scorers' ? 'Голы' : 'ЖК' }}</th><th v-if="mode === 'discipline'" scope="col">КК</th></tr></thead><tbody><tr v-for="(row, index) in rows" :key="row.playerId"><td>{{ index + 1 }}</td><th scope="row">{{ playerName(row) }}</th><td>{{ row.teamShortName || row.teamName || '—' }}</td><td>{{ mode === 'scorers' ? row.goals : row.yellowCards }}</td><td v-if="mode === 'discipline'">{{ row.redCards }}</td></tr></tbody></table>
  <p v-else-if="!loading" class="empty-text">{{ emptyText }}</p>
</template>
<script setup>
import { stripTeamSuffix } from '../utils/matchPresentation'
defineProps({ mode: { type: String, required: true }, rows: { type: Array, required: true }, emptyText: { type: String, required: true }, loading: Boolean })
defineEmits(['update:mode'])
function playerName(row) { const split = value => String(value || '').split(',').map(item => item.trim()).filter(Boolean); return stripTeamSuffix(row.fullName, ...split(row.teamShortName), ...split(row.teamName)) }
</script>
