<template>
  <img v-if="logo && logo !== failedLogo" :src="logo" alt="" class="team-logo" @error="failedLogo = logo" />
  <span v-else class="team-mark" :style="{ '--club': color }" aria-hidden="true">
    <svg viewBox="0 0 42 48" fill="none">
      <path d="M1 4 21 1l20 3v18q0 17-20 25Q1 39 1 22Z" fill="var(--club)" stroke="white" stroke-width="2" />
      <path d="M4.5 7 21 4.5 37.5 7v15q0 14-16.5 21Q4.5 36 4.5 22Z" stroke="white" stroke-opacity=".7" />
      <path d="M9 10h24M16 36h10" stroke="white" stroke-width="2" />
    </svg>
    <span>{{ initials }}</span>
  </span>
</template>

<script setup>
import { computed, ref } from 'vue'

const failedLogo = ref('')
const props = defineProps({
  logo: { type: String, default: '' },
  id: { type: [String, Number], required: true },
  name: { type: String, required: true },
})

// These are visual keys shared by the fixtures and table, not official club colours.
const colors = ['#16754d', '#cb4123', '#3b4ebc', '#9c2751', '#157398',
  '#b12b32', '#6949ac', '#92521c', '#265da5', '#11736f']
const color = computed(() => colors[Number(props.id) % colors.length])
const initials = computed(() => {
  const words = props.name.match(/[\p{L}\p{N}]+/gu) || []
  return words.slice(0, 2).map(word => word[0]).join('').toUpperCase()
})
</script>

<style scoped>
.team-logo {
  flex: none;
  width: var(--crest, 32px);
  height: var(--crest, 32px);
  object-fit: contain;
}
.team-mark {
  display: grid;
  place-items: center;
  width: var(--crest, 32px);
  flex: none;
  color: white;
  font: 700 calc(var(--crest, 32px) * .4) / 1 'Oswald Preview', sans-serif;
}
.team-mark > * { grid-area: 1 / 1; }
.team-mark svg { width: 100%; }
.team-mark span { padding-bottom: 6%; }
</style>
