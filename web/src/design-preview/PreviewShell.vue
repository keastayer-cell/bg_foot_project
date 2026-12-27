<template>
  <LeagueLayout :variant="variant" :comparison-label="comparisonLabel">
    <aside v-if="isTours || variant !== '4'" class="preview-review" aria-label="Сравнение вариантов оформления">
      <span>Варианты «Туров»</span>
      <div role="group" aria-label="Вариант оформления">
        <button v-for="item in variants" :key="item.id" type="button" :aria-pressed="variant === item.id" @click="selectVariant(item.id)">{{ item.label }}</button>
      </div>
      <a href="/">Основной сайт</a>
    </aside>
  </LeagueLayout>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import LeagueLayout from '../tribune/LeagueLayout.vue'

const route = useRoute()
const router = useRouter()
const variants = [{ id: '1', label: 'Протокол' }, { id: '2', label: 'Табло' }, { id: '3', label: 'Ведомость' }, { id: '4', label: 'Трибуна' }]
const validVariant = (value) => variants.some((item) => item.id === value)
const initial = new URLSearchParams(location.search).get('variant')
const variant = ref(validVariant(initial) ? initial : '1')
const comparisonLabel = computed(() => variants.find(item => item.id === variant.value).label)
const isTours = computed(() => route.name === 'tours')
watch(() => route.query.variant, (value) => { if (validVariant(value)) variant.value = value })
function selectVariant(value) {
  if ((value === '4') !== (initial === '4')) {
    const url = new URL('/design-preview.html', location.origin)
    url.search = location.search
    url.searchParams.set('variant', value)
    if (route.query.tour) url.searchParams.set('tour', route.query.tour)
    location.assign(url)
    return
  }
  variant.value = value
  void router.replace({ path: route.name === 'tours' ? '/design-preview.html' : route.path, query: { ...route.query, variant: value } })
}
</script>
