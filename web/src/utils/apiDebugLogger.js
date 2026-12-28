function maskSensitive(value) {
  if (!value || typeof value !== 'object') return value

  if (Array.isArray(value)) {
    return value.map((item) => maskSensitive(item))
  }

  const masked = {}
  for (const [key, fieldValue] of Object.entries(value)) {
    const isSecretField = /password|token|secret|authorization|cookie|api[-_]?key|resetLink|resetPath/i.test(key)
    masked[key] = isSecretField ? '***' : maskSensitive(fieldValue)
  }
  return masked
}

function parseBody(body) {
  if (!body) return null
  if (typeof body !== 'string') return '[non-string body]'

  try {
    return maskSensitive(JSON.parse(body))
  } catch {
    return '[non-JSON body]'
  }
}

function isApiRequest(url, apiBaseUrl) {
  try {
    const resolvedUrl = new URL(url, window.location.origin)
    return resolvedUrl.href.startsWith(apiBaseUrl) || resolvedUrl.pathname.startsWith('/api/')
  } catch {
    return false
  }
}

export function installApiDebugLogger({ apiBaseUrl, enabled }) {
  if (!enabled || window.__footballStatsApiDebugLoggerInstalled) {
    return
  }

  const originalFetch = window.fetch.bind(window)
  window.__footballStatsApiDebugLoggerInstalled = true

  window.fetch = async (input, init = {}) => {
    const requestUrl = typeof input === 'string' ? input : input?.url || ''
    if (!isApiRequest(requestUrl, apiBaseUrl)) {
      return originalFetch(input, init)
    }

    const method = (init.method || 'GET').toUpperCase()
    const startedAt = performance.now()
    const requestBody = parseBody(init.body)
    const requestHeaders = maskSensitive(Object.fromEntries(new Headers(init.headers || input?.headers)))
    const safeUrl = requestUrl.split(/[?#]/)[0]

    console.groupCollapsed(`[API] ${method} ${safeUrl}`)
    console.log('Запрос:', {
      method,
      url: safeUrl,
      headers: requestHeaders,
      body: requestBody,
    })

    try {
      const response = await originalFetch(input, init)
      const durationMs = Math.round(performance.now() - startedAt)

      let responseBody = null
      const contentType = response.headers.get('content-type') || ''
      const clonedResponse = response.clone()

      if (contentType.includes('application/json')) {
        responseBody = maskSensitive(await clonedResponse.json().catch(() => null))
      } else {
        const textBody = await clonedResponse.text().catch(() => '')
        responseBody = textBody ? '[non-JSON response]' : null
      }

      console.log('Ответ:', {
        status: response.status,
        ok: response.ok,
        durationMs,
        body: responseBody,
      })
      console.groupEnd()
      return response
    } catch (error) {
      console.error('Ошибка запроса:', error)
      console.groupEnd()
      throw error
    }
  }
}
