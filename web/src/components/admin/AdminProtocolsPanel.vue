<template>
  <article class="card admin-panel protocol-register">
    <header class="admin-panel-head">
      <p class="admin-panel-kicker">Турнир</p>
      <h3 class="section-title">Протоколы</h3>
      <p class="muted-text">В ZIP входят подтверждённые PDF по турнирам и турам. Отменённые матчи не учитываются.</p>
    </header>
    <div class="register-filter">
      <label>Сезон
        <select v-model="seasonId" :disabled="!!downloading || !seasons.length">
          <option v-for="season in seasons" :key="season.id" :value="season.id">{{ season.name }}</option>
        </select>
      </label>
      <button type="button" class="btn-ghost" :disabled="loading || !!downloading || !seasonId" @click="refresh">Обновить</button>
    </div>
    <p v-if="error" role="alert" class="error-text">{{ error }}</p>
    <p v-if="!seasons.length" class="muted-text">Нет доступных сезонов.</p>
    <p v-else-if="loading" role="status">Загрузка протоколов…</p>
    <p v-else-if="!sections.length && !error">В этом сезоне пока нет матчей для выгрузки.</p>
    <template v-else-if="sections.length">
      <div class="register-total">
        <div><strong>{{ verified }} из {{ total }}</strong> протоколов подтверждено</div>
        <button type="button" class="btn-primary" :disabled="!verified || !!downloading" @click="save()">
          {{ downloading === 'all' ? 'Подготовка ZIP…' : 'Скачать весь сезон (.zip)' }}
        </button>
      </div>
      <div class="register-groups">
        <div v-for="section in sections" :key="section.key" class="register-group">
          <strong>{{ section.label }}</strong>
          <span>{{ section.verified }} из {{ section.total }}</span>
          <button type="button" class="btn-ghost" :disabled="!section.verified || !!downloading"
            :aria-label="'Скачать ZIP · ' + section.label" @click="save(section.key)">
            {{ downloading === section.key ? 'Подготовка…' : 'Скачать ZIP' }}
          </button>
        </div>
      </div>
      <details v-if="pending.length" open>
        <summary>Без подтверждения · {{ pending.length }}</summary>
        <RouterLink v-for="game in pending" :key="game.matchId" class="pending-match"
          :to="{ name: 'match', params: { id: game.matchId } }" target="_blank" rel="noopener">
          <span>
            <small>{{ game.section }} · {{ game.tour }}<template v-if="game.kickoffAt"> · {{ date.format(new Date(game.kickoffAt)) }} МСК</template></small>
            <strong>{{ game.home }} — {{ game.away }}</strong>
          </span>
          <span>{{ matchProtocolStatusLabel(game.status) }}</span>
        </RouterLink>
      </details>
      <p v-else role="status">Все протоколы подтверждены.</p>
    </template>
  </article>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { matchProtocolStatusLabel } from '../../composables/useAdminTours'

const props = defineProps({
  seasons: { type: Array, required: true },
  loadSummary: { type: Function, required: true },
  download: { type: Function, required: true },
})
const seasonId = ref(null)
const loading = ref(false)
const downloading = ref('')
const error = ref('')
const sections = ref([])
const total = computed(() => sections.value.reduce((n, group) => n + group.total, 0))
const verified = computed(() => sections.value.reduce((n, group) => n + group.verified, 0))
const pending = computed(() => sections.value.flatMap(group =>
  group.pending.map(game => ({ ...game, section: group.label }))))
const date = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Moscow' })

let sequence
watch(() => props.seasons, seasons => {
  if (!seasons.some(s => s.id === seasonId.value)) {
    seasonId.value = (seasons.find(s => s.status === 'ACTIVE') || seasons[0])?.id ?? null
  }
}, { immediate: true })
watch(seasonId, refresh, { immediate: true })

async function refresh() {
  const request = Symbol()
  sequence = request
  error.value = ''
  sections.value = []
  loading.value = !!seasonId.value
  if (!seasonId.value) return
  try {
    const result = await props.loadSummary(seasonId.value)
    if (sequence === request) sections.value = result
  } catch (e) {
    if (sequence === request) error.value = e.message || 'Не удалось получить список протоколов.'
  } finally {
    if (sequence === request) loading.value = false
  }
}

async function save(key) {
  if (downloading.value) return
  downloading.value = key || 'all'
  error.value = ''
  try {
    await props.download(seasonId.value, key, props.seasons.find(s => s.id === seasonId.value)?.name)
  } catch (e) {
    error.value = e.message || 'Не удалось скачать архив.'
  } finally {
    downloading.value = ''
  }
}
</script>

<style scoped>
.protocol-register { min-width: 0; overflow-wrap: anywhere; }
.register-filter, .register-total, .register-group, .pending-match {
  display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap;
}
.register-filter { align-items: end; margin: 18px 0; }
.register-filter label { display: grid; flex: 1 1 220px; min-width: 0; gap: 6px; }
.register-filter select { min-width: 0; width: 100%; }
.register-total { background: var(--night, #20232d); color: white; padding: 16px 18px; border-left: 4px solid var(--gold, #ffce26); }
.register-total strong { font: 600 1.55rem var(--display-font, sans-serif); margin-right: 6px; }
.register-group, .pending-match { padding: 12px 4px; border-bottom: 1px solid var(--line, #d8dce4); }
.register-group strong, .pending-match span:first-child { flex: 1 1 180px; }
.register-group span { font-variant-numeric: tabular-nums; margin-right: 10px; }
.protocol-register summary { cursor: pointer; font-size: 1.05rem; font-weight: 700; padding: 20px 0 8px; }
.pending-match small { color: var(--muted, #555d6e); display: block; margin-bottom: 4px; }
.pending-match:hover { background: var(--accent-bg, #fff5d5); }
</style>
