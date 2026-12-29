<template>
  <div class="league-site" :data-page="route.name" :class="'variant-' + variant">
    <a class="preview-skip" href="#league-content" @click.prevent="focusContent">
      {{ route.name === 'tours' ? 'К таблице и матчам' : 'К содержанию' }}
    </a>
    <slot />
    <App />
    <LeaguePicker v-if="tribuneDesktop" />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, provide, ref, toRef, watchEffect } from 'vue'
import { useRoute } from 'vue-router'
import App from '../App.vue'
import LeaguePicker from './LeaguePicker.vue'
import TeamMark from './TeamMark.vue'

const props = defineProps({
  variant: { type: String, default: '4' },
  comparisonLabel: { type: String, default: '' },
})
const variant = toRef(props, 'variant')
const route = useRoute()
const desktop = window.matchMedia('(min-width: 1001px)')
const wide = ref(desktop.matches)
const syncWidth = () => { wide.value = desktop.matches }
desktop.addEventListener('change', syncWidth)
onBeforeUnmount(() => desktop.removeEventListener('change', syncWidth))
const tribuneDesktop = computed(() => variant.value === '4' && wide.value)
provide('tribuneDesktop', tribuneDesktop)
provide('leagueVariant', variant)
provide('designComparison', Boolean(props.comparisonLabel))
provide('clubMark', computed(() => variant.value === '4' ? TeamMark : null))

const pageTitles = {
  help: 'Справка', tours: 'Туры', match: 'Матч', teams: 'Команды', players: 'Игроки', transfers: 'Трансферы',
  'player-profile': 'Игрок', 'team-profile': 'Команда', 'competition-profile': 'Соревнование',
  'hall-of-fame': 'Зал славы', discipline: 'Дисциплина', league: 'О лиге', profile: 'Личный кабинет',
  'team-rep-dashboard': 'Заявки команды', 'team-rep-transfers': 'Трансферы команды',
  'season-applications-review': 'Заявки на сезон', 'reset-password': 'Восстановление пароля',
  'not-found': 'Страница не найдена', admin: 'Админ-панель', 'api-explorer': 'API Explorer',
  'api-explorer-test': 'Проверка API',
}

document.body.classList.add('league-site-body')
watchEffect(() => {
  document.body.dataset.leagueVariant = variant.value
  const title = variant.value === '4' ? pageTitles[route.name] : 'Туры'
  document.title = [title, props.comparisonLabel, 'Футбол Богородск'].filter(Boolean).join(' · ')
})

function focusContent() {
  const main = document.getElementById('league-content')
  main.focus()
  main.scrollIntoView()
}
</script>
