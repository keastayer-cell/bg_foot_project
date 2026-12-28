import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath } from 'node:url'

let apiUrl, dev

export default defineConfig({
  plugins: [
    vue(),
    {
      name: 'league-connect-policy',
      configResolved(config) {
        apiUrl = config.env.VITE_API_BASE_URL || 'http://127.0.0.1:8080'
        dev = config.command === 'serve'
      },
      transformIndexHtml(html) {
        const origins = ["'self'"]
        if (/^https?:\/\//.test(apiUrl)) origins.push(new URL(apiUrl).origin)
        if (dev) origins.push('ws://127.0.0.1:*', 'ws://localhost:*')
        return html.replace("connect-src 'self';", 'connect-src ' + origins.join(' ') + ';')
      },
    },
  ],
  build: {
    rollupOptions: {
      input: {
        main: fileURLToPath(new URL('./index.html', import.meta.url)),
        designPreview: fileURLToPath(new URL('./design-preview.html', import.meta.url)),
      },
    },
  },
  test: {
    exclude: ['e2e/**', 'node_modules/**', 'dist/**'],
  },
  worker: {
    format: 'es',
  },
})
