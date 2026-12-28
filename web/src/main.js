import { createApp } from 'vue'
import LeagueLayout from './tribune/LeagueLayout.vue'
import router from './router'
import { installApiDebugLogger } from './utils/apiDebugLogger'
import './narrow-theme.css'
import './tribune/styles'

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL || 'http://127.0.0.1:8080'
const debugApiLogs = import.meta.env.VITE_DEBUG_API_LOGS === 'true'

installApiDebugLogger({ apiBaseUrl, enabled: debugApiLogs })

createApp(LeagueLayout).use(router).mount('#app')
