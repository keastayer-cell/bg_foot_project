<template>
  <div class="league-matches" :class="`matches-design-${variant}`">
    <RouterLink v-for="match in matches" :key="match.id" :to="target(match)" class="fixture" :aria-label="`${match.homeTeamName} — ${match.awayTeamName}, ${scoreLabel(match)}, ${statusLabel(match.status)}. Открыть матч`">
      <template v-if="variant === '1'">
        <div class="fixture-detail"><time>{{ dateTime(match.kickoffAt) }}</time><span>{{ statusLabel(match.status) }}</span></div>
        <div class="fixture-duel"><strong class="fixture-home">{{ match.homeTeamName }}</strong><span class="fixture-score">{{ scoreLabel(match) }}</span><strong class="fixture-away">{{ match.awayTeamName }}</strong></div>
      </template>
      <template v-else-if="variant === '2'">
        <div class="fixture-detail"><time>{{ dateTime(match.kickoffAt) }}</time><span>{{ statusLabel(match.status) }}</span></div>
        <div class="fixture-two-lines"><strong>{{ match.homeTeamName }}</strong><span class="fixture-score">{{ scorePart(match.homeScore) }}</span><strong>{{ match.awayTeamName }}</strong><span class="fixture-score">{{ scorePart(match.awayScore) }}</span></div>
      </template>
      <template v-else>
        <time class="fixture-date">{{ dateTime(match.kickoffAt) }}</time>
        <div class="fixture-two-lines"><strong>{{ match.homeTeamName }}</strong><span class="fixture-score">{{ scorePart(match.homeScore) }}</span><strong>{{ match.awayTeamName }}</strong><span class="fixture-score">{{ scorePart(match.awayScore) }}</span></div>
        <span class="fixture-status">{{ statusLabel(match.status) }}</span>
      </template>
    </RouterLink>
  </div>
</template>
<script setup>
import { RouterLink } from 'vue-router'
defineProps({ matches: { type: Array, required: true }, variant: { type: String, required: true }, target: { type: Function, required: true }, dateTime: { type: Function, required: true }, scoreLabel: { type: Function, required: true }, statusLabel: { type: Function, required: true } })
function scorePart(value) { return Number.isInteger(value) ? value : '—' }
</script>
