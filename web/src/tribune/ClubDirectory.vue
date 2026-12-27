<template>
  <div class="club-directory">
    <header>
      <h1>Команды <span v-if="!busy" aria-live="polite">{{ visible.length }}</span></h1>
      <div v-if="!busy" class="club-search">
        <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/></svg>
        <input ref="field" v-model="search" aria-label="Поиск по названию команды"
          placeholder="Найти команду" @keydown.esc="clearSearch" />
        <button v-if="search" type="button" aria-label="Сбросить поиск" @click="clearSearch">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 6 12 12M6 18 18 6"/></svg>
        </button>
      </div>
    </header>
    <div v-if="!busy && teams.length" role="group" aria-label="Первая буква названия" class="club-letters">
      <button type="button" :aria-pressed="!initial && !search" @click="selectInitial('')">Все</button>
      <button v-for="letter in alphabet" :key="letter" type="button"
        :aria-pressed="initial === letter" @click="selectInitial(letter)">{{ letter }}</button>
    </div>
    <div v-if="!busy && visible.length" class="club-grid">
      <RouterLink v-for="team in visible" :key="team.id" :to="teamProfileLocation(team)" class="club-entry">
        <TeamMark :id="team.id" :name="team.name" :logo="team.logoDataUrl" />
        <span>{{ team.name }}<small v-if="team.city && !team.name.includes(team.city)">{{ team.city }}</small></span>
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 12h16m-7-7 7 7-7 7"/></svg>
      </RouterLink>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { teamProfileLocation } from '../utils/publicUrls'
import TeamMark from './TeamMark.vue'

const props = defineProps({
  teams: { type: Array, required: true },
  matches: { type: Array, required: true },
  busy: Boolean,
})
const search = defineModel({ type: String, required: true })
const field = ref(null)
const initial = ref('')
const first = team => team.name.trim().charAt(0).toUpperCase()
const alphabet = computed(() => [...new Set(props.teams.map(first))])
const visible = computed(() => initial.value ? props.teams.filter(team => first(team) === initial.value) : props.matches)
watch(search, value => {
  if (value) initial.value = ''
})

function selectInitial(letter) {
  search.value = ''
  initial.value = letter
}
function clearSearch() {
  selectInitial('')
  field.value.focus()
}
</script>

<style scoped>
.club-directory { --crest: 58px; }
.club-directory header, .club-letters, .club-search, .club-entry, .club-directory h1 {
  display: flex;
  align-items: center;
}
.club-directory header { padding: 24px 28px; justify-content: space-between; background: var(--night); color: white; }
.club-directory h1 { font: 650 2.45rem/1.2 var(--headline); text-transform: uppercase; gap: 16px; }
.club-directory h1 span { color: var(--gold); font-variant-numeric: tabular-nums; }
.club-directory svg { fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; width: 20px; flex: none; }
.club-search { position: relative; width: 360px; color: var(--muted); }
.club-search > svg { position: absolute; left: 14px; pointer-events: none; }
.club-directory .club-search input { width: 100%; padding: 10px 46px; }
.club-search button { position: absolute; right: 0; width: 44px; height: 100%; display: grid; place-items: center; }
.club-directory button { background: transparent; color: var(--ink); border: none; padding: 0; }
.club-letters { background: white; gap: 6px; flex-wrap: wrap; padding: 10px 20px; }
.club-letters button { min-width: 40px; height: 38px; padding-inline: 10px; font-size: .95rem; font-weight: 600; }
.club-letters button:hover { background: var(--bg); }
.club-letters button[aria-pressed=true] { background: var(--gold); }
.club-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-top: 20px; }
.club-entry { min-height: 114px; background: white; gap: 18px; padding: 18px 20px; color: var(--ink); }
.club-entry > span:not(.team-mark) { font: 600 1.25rem/1.25 var(--headline); overflow-wrap: anywhere; }
.club-entry small { display: block; font: 400 .86rem/1.5 'Golos Preview', sans-serif; color: var(--muted); margin-top: 4px; }
.club-entry svg { margin-left: auto; opacity: 0; }
.club-entry:is(:hover,:focus-visible) { box-shadow: inset 0 -4px var(--gold); }
.club-entry:is(:hover,:focus-visible) svg { opacity: 1; }
@media(max-width: 1220px) {
  .club-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}
</style>
