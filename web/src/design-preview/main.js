import { createApp } from 'vue'
import { createRouter, createWebHistory, createWebHashHistory } from 'vue-router'
import { routes } from '../router/routes'
import { requireRouteAccess } from '../router/authGuard'
import { cleanCompetitionUrl } from '../store/competitionContext'
import PreviewShell from './PreviewShell.vue'
import '../legacy-theme.css'
import ComparisonMatches from './ComparisonMatches.vue'
import '../tribune/styles'
import './variants.css'

// Hash routes keep deep links inside the standalone preview on reload.
const tribune = new URLSearchParams(location.search).get('variant') === '4'
const router = createRouter({
  history: tribune ? createWebHashHistory() : createWebHistory(),
  scrollBehavior(to, from, saved) {
    if (tribune && to.path !== from.path) return saved || { top: 0 }
  },
  routes: routes.map((route) => {
    if (route.name === 'tours') return { ...route, alias: '/design-preview.html' }
    return route
  }),
})
router.beforeEach(cleanCompetitionUrl)
router.beforeEach(requireRouteAccess)
createApp(PreviewShell).provide('comparisonMatches', ComparisonMatches).use(router).mount('#app')
