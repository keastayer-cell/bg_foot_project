<template>
  <Match v-if="variant === '4'" class="match-preview" time-zone="Europe/Moscow">
    <template #scoreboard="board">
      <MatchBoard v-bind="board" />
    </template>
    <template #player="{ player, displayName }">
      <RouterLink class="player-name-single-line" :to="{ name: 'player-profile', params: { playerId: player.playerId } }">{{ displayName }}</RouterLink>
    </template>
    <template #lineup-title="{ lineup, match }">
      <h2 class="lineup-name">
        <TeamMark :id="lineup.teamId" :name="lineup.teamName"
          :logo="lineup.teamId === match.homeTeam.id ? match.homeTeam.logoDataUrl : match.awayTeam.logoDataUrl" />
        <span class="sr-only">Состав команды </span>{{ lineup.teamName }}
      </h2>
    </template>
  </Match>
  <Match v-else />
</template>
<script setup>
import { inject } from 'vue'
import Match from '../pages/Match.vue'
import MatchBoard from './MatchBoard.vue'
import TeamMark from './TeamMark.vue'
import './match.css'
const variant = inject('leagueVariant')
</script>
