<template>
  <div class="match-days" :class="{ 'single-game': matches.length === 1 }">
    <section v-for="day in days" :key="day.date" class="match-day">
      <header>
        <h3>{{ day.date }}</h3>
        <span v-if="day.allVerified && !allVerified">Протоколы подтверждены</span>
        <span v-if="day === firstDatedDay" aria-label="Время матчей по Москве">МСК</span>
      </header>
      <RouterLink
        v-for="{ match, time, winner, upcoming } in day.games"
        :key="match.id"
        :to="target(match)"
        class="match-pair"
        :class="winner"
        :aria-label="`${match.homeTeamName} — ${match.awayTeamName}, ${scoreLabel(match)}, ${time}, ${statusLabel(match.status)}. Открыть матч`"
        @mouseenter="hovered = match"
        @mouseleave="hovered = null"
        @focus="focused = match"
        @blur="focused = null"
      >
        <span class="club home-club">
          <strong>{{ match.homeTeamName }}</strong>
          <TeamMark :id="match.homeTeamId" :logo="logos.get(match.homeTeamId)" :name="match.homeTeamName" />
        </span>
        <span class="match-result">
          <time v-if="upcoming && time" class="kickoff" :datetime="match.kickoffAt">{{ time }}</time>
          <template v-else>
            <b>{{ scoreLabel(match) }}</b>
            <time v-if="time" :datetime="match.kickoffAt">{{ time }}</time>
          </template>
        </span>
        <span class="club away-club">
          <TeamMark :id="match.awayTeamId" :logo="logos.get(match.awayTeamId)" :name="match.awayTeamName" />
          <strong>{{ match.awayTeamName }}</strong>
        </span>
        <small v-if="!day.allVerified">{{ statusLabel(match.status) }}</small>
      </RouterLink>
    </section>
    <p v-if="allVerified" class="verified-tour">
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m4 12 5 5L20 6" /></svg>
      Протоколы подтверждены
    </p>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import TeamMark from './TeamMark.vue'
import { winnerClass } from './matchDisplay'

const props = defineProps({
  matches: { type: Array, required: true },
  logos: { type: Map, required: true },
  target: { type: Function, required: true },
  scoreLabel: { type: Function, required: true },
  statusLabel: { type: Function, required: true },
})
const emit = defineEmits(['highlight'])
const hovered = ref(null)
const focused = ref(null)
watch(() => hovered.value ?? focused.value, match => emit('highlight', match))
onBeforeUnmount(() => emit('highlight', null))

const allVerified = computed(() => props.matches.length > 0 && props.matches.every(match => match.status === 'VERIFIED'))

const dayFormat = new Intl.DateTimeFormat('ru-RU', {
  timeZone: 'Europe/Moscow',
  weekday: 'long', day: 'numeric', month: 'long', year: 'numeric',
})
const timeFormat = new Intl.DateTimeFormat('ru-RU', { timeZone: 'Europe/Moscow', hour: '2-digit', minute: '2-digit' })

const days = computed(() => {
  const groups = new Map()
  for (const match of props.matches) {
    const kickoff = new Date(match.kickoffAt)
    const dated = match.kickoffAt && Number.isFinite(kickoff.getTime())
    const date = dated ? dayFormat.format(kickoff) : 'Дата не указана'
    if (!groups.has(date)) groups.set(date, { date, games: [], allVerified: true })
    const group = groups.get(date)
    group.games.push({
      match,
      time: dated ? timeFormat.format(kickoff) : '',
      winner: winnerClass(match),
      upcoming: ['SCHEDULED', 'LINEUPS_SUBMITTED'].includes(match.status),
    })
    if (match.status !== 'VERIFIED') group.allVerified = false
  }
  return [...groups.values()]
})

const firstDatedDay = computed(() => days.value.find(day => day.games.some(game => game.time)))
</script>
