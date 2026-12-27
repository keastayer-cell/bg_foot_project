import { createRouter, createWebHistory } from 'vue-router'
import { requireRouteAccess } from './authGuard'
import { routes } from './routes'
import { cleanCompetitionUrl } from '../store/competitionContext'

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior(to, from, saved) {
    if (to.path !== from.path) return saved || { top: 0 }
  },
})

router.beforeEach(cleanCompetitionUrl)
router.beforeEach(requireRouteAccess)

export default router
