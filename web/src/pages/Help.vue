<template>
  <section class="help" aria-labelledby="help-title">
    <header class="help-heading">
      <h1 id="help-title">Справка</h1>
      <label class="help-search">
        <UiIcon name="search" :size="20" />
        <input v-model="query" type="search" aria-label="Поиск по всем памяткам и вопросам" placeholder="Найти в справке" />
      </label>
    </header>

    <nav class="help-roles" aria-label="Памятки по ролям">
      <RouterLink v-for="(item, key) in roles" :key="key" :to="roleLink(key)"
        :aria-current="!searching && key === role ? 'page' : undefined" @click="query = ''">
        {{ key === 'team' ? 'Представителю' : item.title }}
      </RouterLink>
    </nav>

    <div v-if="searching" class="help-results" role="status">
      <strong>{{ matches.length + questions.length ? 'Результаты по всем ролям' : 'Ничего не найдено. Попробуйте другое слово.' }}</strong>
      <button type="button" @click="query = ''">Сбросить поиск</button>
    </div>
    <div v-if="matches.length || questions.length" class="help-columns">
      <div v-if="matches.length" class="help-guides">
        <article v-for="key in matches" :key="key">
          <header class="help-subhead">
            <h2>{{ searching ? roles[key].title : 'Памятка' }}</h2>
            <button type="button" @click="copyGuide(key)">
              <UiIcon name="copy" />{{ copied === key ? 'Скопировано' : 'Копировать памятку' }}
            </button>
          </header>
          <ol>
            <li v-for="(step, index) in roles[key].steps" :key="index" :class="{ hit: searching && found(step) }">
              {{ step }}
            </li>
          </ol>
          <RouterLink v-if="searching" :to="roleLink(key)" class="help-more" @click="query = ''">
            Все вопросы по роли <UiIcon name="arrow-right" />
          </RouterLink>
        </article>
      </div>
      <aside v-if="questions.length" class="help-faq" aria-labelledby="questions-title">
        <h2 id="questions-title">Частые вопросы</h2>
        <details v-for="q in questions" :id="'help-' + q.id" :key="role + q.id" :open="!searching && current?.id === q.id">
          <summary>{{ q.title }}<UiIcon name="chevron-down" /></summary>
          <p>{{ q.answer }}</p>
          <button type="button" @click="copyQuestion(q)">
            <UiIcon name="copy" />{{ copied === q.id ? 'Ссылка скопирована' : 'Скопировать ссылку' }}
          </button>
        </details>
      </aside>
    </div>
    <div v-if="fallback" class="help-fallback">
      <label>Выделите и скопируйте текст вручную
        <textarea readonly :value="fallback" @focus="$event.target.select()" />
      </label>
      <button type="button" @click="fallback = ''">Закрыть</button>
    </div>
    <span class="sr-only" role="status">{{ copied ? 'Скопировано' : '' }}</span>
  </section>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import UiIcon from '../components/UiIcon.vue'
import guide from '../data/guideHelp.json'
import { useAuth } from '../store/auth'
import { copyTextToClipboard } from '../utils/vkClipboard'

const route = useRoute()
const router = useRouter()
const { hasRole } = useAuth()
const { roles } = guide
const query = ref('')
const copied = ref('')
const fallback = ref('')
let timer
onBeforeUnmount(() => clearTimeout(timer))

const current = computed(() => guide.questions.find(q => q.id === route.query.question))
const role = computed(() => {
  const requested = route.query.role
  const preferred = hasRole('SUPER_ADMIN') ? 'organizer' : hasRole('REFEREE') ? 'referee' : hasRole('TEAM_REP') ? 'team' : 'fan'
  const key = typeof requested === 'string' && Object.hasOwn(roles, requested) ? requested : preferred
  return current.value && !current.value.roles.includes(key) ? current.value.roles[0] : key
})
const roleLink = key => ({ name: 'help', query: { role: key } })
const normalize = text => text.toLowerCase().replaceAll('ё', 'е')
  .replace(/дисквалификаци[а-я]*/g, 'дисквалификаци').trim()
const terms = computed(() => normalize(query.value).split(/\s+/).filter(Boolean))
const searching = computed(() => terms.value.length > 0)
const found = text => terms.value.every(term => normalize(text).includes(term))
const matches = computed(() => searching.value
  ? Object.keys(roles).filter(key => found([roles[key].title, ...roles[key].steps].join(' ')))
  : [role.value])
const questions = computed(() => guide.questions.filter(q => searching.value
  ? found(q.title + ' ' + q.answer) : q.roles.includes(role.value)))

watch(() => route.fullPath, async () => {
  query.value = ''
  fallback.value = ''
  if (!current.value) return
  await nextTick()
  await new Promise(resolve => requestAnimationFrame(resolve))
  const item = document.getElementById('help-' + current.value?.id)
  if (item) {
    item.open = true
    item.scrollIntoView({ block: 'center' })
  }
}, { immediate: true })

async function copy(key, value) {
  fallback.value = ''
  try {
    await copyTextToClipboard(value)
    copied.value = key
    clearTimeout(timer)
    timer = setTimeout(() => { copied.value = '' }, 2200)
  } catch {
    fallback.value = value
    await nextTick()
    document.querySelector('.help-fallback textarea')?.focus()
  }
}
function copyGuide(key) {
  const item = roles[key]
  copy(key, [item.title, ...item.steps.map((step, i) => (i + 1) + '. ' + step)].join('\n\n'))
}
function copyQuestion(q) {
  const target = router.resolve({ name: 'help', query: { role: q.roles.includes(role.value) ? role.value : q.roles[0], question: q.id } })
  copy(q.id, new URL(target.href, window.location.href).href)
}
</script>

<style scoped>
.help { padding-top: clamp(14px, 2vw, 28px); display: grid; gap: 20px; min-width: 0; color: var(--ink); overflow-wrap: anywhere; }
.help-heading, .help-subhead, .help-results { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.help h1, .help h2 { margin: 0; text-transform: uppercase; font: 650 1.6rem/1.15 var(--headline); }
.help h1 { font-size: clamp(2rem, 4vw, 3.25rem); }
.help-search { display: flex; align-items: center; gap: 12px; width: min(100%, 410px); background: white; padding-inline: 16px; border: 1px solid var(--rule); }
.help-search:focus-within { outline: 2px solid var(--brand); }
.help .help-search input { min-width: 0; width: 100%; height: 48px; border: none; background: white; padding: 0; font: 400 1rem var(--body-font); color: var(--ink); outline: none; box-shadow: none; }
.help-roles { display: grid; grid-template-columns: repeat(4,minmax(0,1fr)); background: var(--night); }
.help-roles a { display: grid; place-items: center; min-height: 52px; color: white; font-weight: 600; text-decoration: none; padding: 6px; }
.help-roles a:hover { background: var(--brand); }
.help-roles a[aria-current=page] { background: var(--gold); color: var(--ink); }
.help-roles a:focus-visible { outline: 3px solid white; outline-offset: -5px; }
.help-columns { display: grid; grid-template-columns: minmax(0, 1.3fr) minmax(0, 1fr); align-items: start; gap: 20px; }
.help-columns > :only-child { grid-column: 1/-1; }
.help-guides { display: grid; gap: 18px; }
.help article, .help-faq, .help-fallback { background: white; padding: clamp(16px,2vw,28px); border-radius: 4px; }
.help-subhead, .help-faq h2 { min-height: 54px; border-bottom: 2px solid var(--ink); padding-bottom: 8px; }
.help-faq h2 { display: flex; align-items: center; }
.help ol { list-style: none; margin: 0; padding: 0; counter-reset: step; }
.help li { display: grid; grid-template-columns: 32px 1fr; gap: 14px; line-height: 1.55; padding: 18px 0; counter-increment: step; }
.help li::before { content: counter(step, decimal-leading-zero); font: 600 1.35rem/1.15 var(--headline); color: var(--brand); }
.help li:last-child { padding-bottom: 0; }
.help li + li, .help details + details { border-top: 1px solid var(--line); }
.help .hit { background: var(--accent-bg); }
.help details { scroll-margin-top: 12px; }
.help summary { display: flex; align-items: center; justify-content: space-between; gap: 12px; cursor: pointer; padding: 16px 0; font-weight: 600; line-height: 1.4; }
.help summary::-webkit-details-marker { display: none; }
.help summary svg { flex-shrink: 0; }
.help details[open] summary { color: var(--brand); }
.help details[open] summary svg { transform: rotate(180deg); }
.help p { margin: 0; line-height: 1.55; }
.help button, .help-more { display: inline-flex; align-items: center; justify-content: center; gap: 7px; color: var(--brand); font: 600 .875rem var(--body-font); background: transparent; padding: 0; border: none; cursor: pointer; min-height: 44px; }
.help button:hover, .help-more:hover { text-decoration: underline; }
.help-fallback textarea { display: block; width: 100%; min-height: 120px; }
@media (max-width: 900px) {
  .help-columns { grid-template-columns: minmax(0,1fr); }
  .help-results + .help-columns .help-faq { order: -1; }
}
@media (max-width: 660px) {
  .help { gap: 14px; }
  .help-search { width: 100%; }
  .help-roles { grid-template-columns: repeat(2,minmax(0,1fr)); }
  .help-roles a { font-size: .875rem; min-height: 46px; }
  .help h2 { font-size: 1.35rem; }
  .help li { grid-template-columns: 26px 1fr; gap: 10px; }
  .help-subhead { gap: 4px; }
  .help-subhead button { font-size: .8rem; }
}
</style>
