<template>
  <section class="scoreboard" :class="winnerClass(match.protocol || {})">
    <header>
      <strong>{{ match.tourName }}</strong>
      <span>{{ match.seasonName }}</span>
    </header>
    <time v-if="date" :datetime="match.kickoffAt">{{ date }}<template v-if="!isUpcoming"> · {{ kickoff }} МСК</template></time>
    <div class="scoreboard-teams">
      <h1 class="sr-only">{{ match.homeTeam.name }} — {{ match.awayTeam.name }}</h1>
      <RouterLink class="club home-club" :to="teamProfileLocation(match.homeTeam, { seasonId: match.seasonId })">
        <strong>{{ match.homeTeam.name }}</strong>
        <TeamMark :id="match.homeTeam.id" :name="match.homeTeam.name" :logo="match.homeTeam.logoDataUrl" />
      </RouterLink>
      <div class="board-score">
        <template v-if="isUpcoming">{{ kickoff }}<small>МСК</small></template>
        <template v-else>{{ score }}</template>
      </div>
      <RouterLink class="club away-club" :to="teamProfileLocation(match.awayTeam, { seasonId: match.seasonId })">
        <TeamMark :id="match.awayTeam.id" :name="match.awayTeam.name" :logo="match.awayTeam.logoDataUrl" />
        <strong>{{ match.awayTeam.name }}</strong>
      </RouterLink>
    </div>
    <p v-if="result">{{ result }}</p>
    <div v-if="homeGoals || awayGoals" class="scorers">
      <span>{{ homeGoals }}</span>
      <b>Голы</b>
      <span>{{ awayGoals }}</span>
    </div>
    <p v-if="match.venue">{{ match.venue.name }}<template v-if="match.venue.address"> · {{ match.venue.address }}</template></p>
    <p v-if="match.scheduleStatus === 'RESCHEDULED' && match.originalKickoffAt">Перенесён с {{ format(match.originalKickoffAt, { dateStyle: 'short', timeStyle: 'short' }) }} МСК</p>
    <p v-if="match.scheduleChangeReason">Причина переноса или отмены — {{ match.scheduleChangeReason }}</p>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { teamProfileLocation } from '../utils/publicUrls'
import TeamMark from './TeamMark.vue'
import { winnerClass } from './matchDisplay'

const props = defineProps({
  match: { type: Object, required: true },
  result: String,
  savedStats: { type: Function, required: true },
  playerName: { type: Function, required: true },
})

function format(value, options) {
  if (!value || !Number.isFinite(Date.parse(value))) return ''
  return new Intl.DateTimeFormat('ru-RU', { ...options, timeZone: 'Europe/Moscow' }).format(new Date(value))
}
const date = computed(() => format(props.match.kickoffAt, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }))
const kickoff = computed(() => format(props.match.kickoffAt, { timeStyle: 'short' }))
const isUpcoming = computed(() => kickoff.value && props.match.scheduleStatus !== 'CANCELLED'
  && ['SCHEDULED', 'LINEUPS_SUBMITTED'].includes(props.match.protocol?.status || props.match.scheduleStatus))
const score = computed(() => {
  const protocol = props.match.protocol
  if (['LIVE', 'VERIFIED', 'FINISHED'].includes(protocol?.status)
    && Number.isInteger(protocol.homeScore) && Number.isInteger(protocol.awayScore)) {
    return protocol.homeScore + ' : ' + protocol.awayScore
  }
  return '—'
})

function goals(lineup) {
  if (props.match.protocol?.status !== 'VERIFIED') return ''
  return (lineup?.players || []).flatMap(player => {
    const count = props.savedStats(lineup.teamId, player.playerId).goals
    if (!count) return []
    return [props.playerName(lineup, player) + (count > 1 ? ' × ' + count : '')]
  }).join(', ')
}
const homeGoals = computed(() => goals(props.match.homeLineup))
const awayGoals = computed(() => goals(props.match.awayLineup))
</script>
