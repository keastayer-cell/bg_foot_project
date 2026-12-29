<template>
  <header class="league-header">
    <RouterLink class="league-identity" to="/" aria-label="Футбол Богородск — на главную">
      <img :src="emblem" alt="Эмблема футбольной лиги Богородска" width="48" height="48" />
      <span><strong>Футбол<br class="brand-break" /> Богородск</strong><small>Богородск, Нижегородская область</small></span>
    </RouterLink>
    <nav class="league-nav" aria-label="Разделы лиги" :class="{ 'nav-expanded': expanded }" @keydown.esc="expanded = false">
      <RouterLink to="/">Туры</RouterLink><RouterLink to="/teams">Команды</RouterLink><RouterLink to="/players">Игроки</RouterLink>
      <button v-if="variant === '4'" class="nav-expand" type="button" :aria-expanded="expanded" @click="expanded = !expanded">
        {{ expanded ? 'Свернуть' : 'Ещё' }}
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 9 6 6 6-6" /></svg>
      </button>
      <RouterLink to="/transfers">Трансферы</RouterLink><RouterLink to="/hall-of-fame">Зал славы</RouterLink><RouterLink to="/league">О лиге</RouterLink>
      <RouterLink v-if="variant === '4'" to="/help">Справка</RouterLink>
      <RouterLink v-if="showAdmin" to="/admin">Админ-панель</RouterLink><RouterLink v-if="showApi" to="/api-explorer">API Explorer</RouterLink>
    </nav>
    <div class="league-account">
      <NotificationBell />
      <template v-if="authenticated && user">
        <button class="account-button" type="button" :title="user.name" @click="openProfile"><span>{{ user.name }}</span><small v-if="teamLabel">{{ teamLabel }}</small></button><button class="account-button" type="button" @click="logout">Выйти</button>
      </template>
      <button v-else class="account-button" type="button" @click="openLogin">Войти<span class="registration-label"> / Регистрация</span></button>
    </div>
    <RouterLink v-if="authenticated && showTeamRep" class="mobile-team-rep-link" to="/team-rep-dashboard">
      <span>Кабинет команды</span><span>{{ user?.teamName }}</span>
    </RouterLink>
  </header>
</template>
<script setup>
import { inject, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import NotificationBell from '../components/NotificationBell.vue'
import emblem from '../assets/league-emblem.png'
const variant = inject('leagueVariant')
const route = useRoute()
const expanded = ref(false)
watch(() => route.fullPath, () => { expanded.value = false })

defineProps({ openLogin: { type: Function, required: true }, openProfile: { type: Function, required: true }, logout: { type: Function, required: true }, user: { type: Object, default: null }, authenticated: Boolean, teamLabel: { type: String, default: '' }, showAdmin: Boolean, showApi: Boolean, showTeamRep: Boolean })
</script>
