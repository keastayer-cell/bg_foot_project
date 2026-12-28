<template>
  <component :is="single ? 'router-link' : 'article'" class="cup-tie"
    :class="{ 'cup-final': tie.roundCode === 'FINAL' }"
    :to="single ? target(single) : undefined">
    <h3>{{ heading }}</h3>
    <div v-for="entry in participants" :key="entry.side" class="cup-team"
      :class="{ 'cup-pending': !entry.team, 'cup-winner': entry.winner }">
      <TeamMark v-if="entry.team" :id="entry.team.id" :name="entry.team.name" :logo="entry.team.logoDataUrl" />
      <svg v-else class="cup-unknown" viewBox="0 0 32 36" aria-hidden="true">
        <path d="M2 4 16 1 30 4v12c0 9-6 15-14 19C8 31 2 25 2 16Z" fill="none" stroke="currentColor" stroke-width="1.6" stroke-dasharray="4 3"/>
        <path d="M12 14a4 4 0 1 1 7 2l-3 3v1m0 3v1" fill="none" stroke="currentColor" stroke-width="2.2"/>
      </svg>
      <span>{{ entry.label }}</span>
      <span v-if="entry.winner && !bye" class="sr-only">Победитель пары</span>
      <b v-if="entry.score != null">{{ entry.score }}<small v-if="entry.penalties != null"> ({{ entry.penalties }})</small></b>
    </div>
    <div v-if="tie.homePenaltyScore != null" class="cup-note">В скобках — серия пенальти</div>
    <footer>
      <template v-if="games.length">
        <component :is="single ? 'span' : 'router-link'" v-for="game in games" :key="game.id"
          class="cup-game" :to="single ? undefined : target(game)">
          <span v-if="!single">Матч {{ game.legNumber }} ·</span>
          <time v-if="game.kickoffAt" :datetime="game.kickoffAt">{{ kickoff(game.kickoffAt) }}</time>
          <span v-else>Дата не назначена</span>
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M4 12h16m-7-7 7 7-7 7"/></svg>
          <span class="sr-only">Открыть матч</span>
        </component>
      </template>
      <span v-else-if="automaticBronze">Без матча за третье место</span>
      <span v-else-if="bye">Проход без игры</span>
      <span v-else-if="!tie.homeTeam || !tie.awayTeam">Участники определяются</span>
      <span v-else>Дата не назначена</span>
    </footer>
  </component>
</template>

<script setup>
import { computed } from 'vue'
import { matchPageLocation } from '../utils/publicUrls'
import TeamMark from './TeamMark.vue'

const props = defineProps({
  tie: { type: Object, required: true },
  ties: { type: Map, required: true },
  seasonId: { type: [Number, String], required: true },
})

const games = computed(() => props.tie.matches || [])
const single = computed(() => games.value.length === 1 ? games.value[0] : null)
const bye = computed(() => props.tie.status === 'BYE')
const automaticBronze = computed(() => props.tie.roundCode === 'THIRD_PLACE'
  && (bye.value || (props.tie.homeSourceTieId && !props.tie.awaySourceTieId)))
const heading = computed(() => {
  const { roundCode, slotOrder, title } = props.tie
  if (roundCode === 'SEMIFINAL') return 'Полуфинал ' + slotOrder
  if (roundCode === 'QUARTERFINAL') return 'Четвертьфинал ' + slotOrder
  if (roundCode === 'THIRD_PLACE') return automaticBronze.value ? '3-е место' : 'За 3-е место'
  return title
})

function pending(side) {
  const source = props.ties.get(props.tie[side + 'SourceTieId'])
  if (!source) return 'Участник не определён'
  const stage = { SEMIFINAL: 'полуфинала', QUARTERFINAL: 'четвертьфинала' }[source.roundCode] || 'пары'
  if (props.tie[side + 'SourceResult'] === 'LOSER') {
    return source.roundCode === 'SEMIFINAL' ? 'Проигравший в полуфинале ' + source.slotOrder : 'Проигравший в паре ' + source.slotOrder
  }
  return 'Победитель ' + stage + ' ' + source.slotOrder
}

const participants = computed(() => (automaticBronze.value && !bye.value ? ['home'] : ['home', 'away']).map(side => {
  const team = props.tie[side + 'Team']
  const key = side === 'home' ? 'Home' : 'Away'
  return {
    side, team,
    label: team?.name || team?.shortName || pending(side),
    winner: Boolean(team && team.id === props.tie.winnerTeam?.id),
    score: props.tie['aggregate' + key + 'Score'],
    penalties: props.tie[side + 'PenaltyScore'],
  }
}).filter(entry => !bye.value || entry.team))

const moscow = new Intl.DateTimeFormat('ru-RU', {
  day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: 'Europe/Moscow',
})
function kickoff(value) {
  const date = new Date(value)
  return Number.isFinite(date.getTime()) ? moscow.format(date) + ' МСК' : 'Дата не назначена'
}

function target(game) {
  return matchPageLocation(game.id, { returnContext: 'playoff', seasonId: String(props.seasonId) })
}
</script>
