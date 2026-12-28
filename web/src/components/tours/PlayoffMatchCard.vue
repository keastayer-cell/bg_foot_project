<template>
  <component
    :is="singleMatch ? 'router-link' : 'article'"
    :to="singleMatch ? matchTarget(card.matchId) : undefined"
    class="playoff-match-card"
    :class="{
      'playoff-match-card-center': center,
      'is-placeholder': !card.matchId,
      'is-clickable': singleMatch,
      'is-third-place': card.roundKey === 'THIRD_PLACE',
    }"
    :aria-label="singleMatch ? `Открыть матч: ${card.homeTeamName} — ${card.awayTeamName}` : undefined"
    :title="singleMatch ? 'Открыть страницу матча' : undefined"
  >
    <div class="playoff-match-card-head">
      <span class="playoff-match-card-badge">{{ card.badge }}</span>
      <span v-if="card.dateLabel" class="playoff-match-card-date">{{ card.dateLabel }}</span>
    </div>
    <div class="playoff-match-card-body">
      <div class="playoff-team-slot">
        <strong>{{ card.homeTeamName }}</strong>
        <span class="playoff-team-score">{{ card.homeScoreLabel }}</span>
      </div>
      <div class="playoff-team-slot">
        <strong>{{ card.awayTeamName }}</strong>
        <span class="playoff-team-score">{{ card.awayScoreLabel }}</span>
      </div>
    </div>
    <div v-if="card.statusLabel || card.tourLabel" class="playoff-match-card-footer">
      <span class="muted-text">{{ card.statusLabel }}</span>
      <span v-if="card.tourLabel" class="muted-text">{{ card.tourLabel }}</span>
    </div>
    <div v-if="card.matchIds?.length > 1" class="playoff-legs">
      <RouterLink v-for="(id, index) in card.matchIds" :key="id" :to="matchTarget(id)">
        <span>Матч {{ index + 1 }}</span><UiIcon name="chevron-right" :size="13" />
      </RouterLink>
    </div>
    <span v-else-if="card.matchId" class="playoff-match-card-open" aria-hidden="true"><span>Открыть матч</span><UiIcon name="chevron-right" :size="13" /></span>
  </component>
</template>

<script setup>
import UiIcon from '../UiIcon.vue'
import { computed } from 'vue'
import { matchPageLocation } from '../../utils/publicUrls'

const props = defineProps({
  card: {
    type: Object,
    required: true,
  },
  center: {
    type: Boolean,
    default: false,
  },
  seasonId: {
    type: [String, Number],
    default: '',
  },
})

const singleMatch = computed(() => Boolean(props.card.matchId) && !(props.card.matchIds?.length > 1))

function matchTarget(id) {
  return matchPageLocation(id, {
    returnContext: 'playoff',
    ...(props.seasonId ? { seasonId: String(props.seasonId) } : {}),
  })
}
</script>

<style scoped>
.playoff-legs {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 4px;
  font-size: .8125rem;
  font-weight: 600;
}
.playoff-legs a { color: var(--brand, currentColor); }
.playoff-legs a:hover { text-decoration: underline; }
</style>
