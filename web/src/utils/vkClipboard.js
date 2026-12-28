import { publicSlug } from './publicUrls'

export function sanitizeVkFilename(name) {
  const source = String(name ?? '').trim().replace(/\.png$/i, '')
  const slug = publicSlug(source, 'card').slice(0, 100).replace(/^-+|-+$/g, '') || 'card'
  const prefixed = slug === 'football-bg' || slug.startsWith('football-bg-') ? slug : `football-bg-${slug}`
  return `${prefixed}.png`
}

export function downloadImageBlob(blob, filename = 'football-bg.png') {
  if (!blob) throw new Error('Не удалось создать изображение')
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = sanitizeVkFilename(filename)
  link.style.display = 'none'
  document.body.appendChild(link)
  try {
    link.click()
  } finally {
    link.remove()
    // Give mobile browsers time to start reading the downloaded file.
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
}

export async function copyImageBlobToClipboard(blobPromise, filename = 'football-bg.png') {
  const promise = Promise.resolve(blobPromise)
  // The browser may reject clipboard access before the image finishes rendering.
  promise.catch(() => {})

  if (typeof navigator !== 'undefined' && navigator.clipboard?.write && typeof ClipboardItem !== 'undefined') {
    try {
      // Start the write synchronously to preserve the user gesture in Safari.
      await navigator.clipboard.write([new ClipboardItem({ 'image/png': promise })])
      return { mode: 'clipboard' }
    } catch {
      // Fall back to a download below.
    }
  }

  const blob = await promise
  downloadImageBlob(blob, filename)
  return { mode: 'download' }
}

export async function copyTextToClipboard(text) {
  const value = String(text ?? '')
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(value)
      return { mode: 'clipboard' }
    } catch {
      // Use the legacy copy command when the async API is blocked.
    }
  }

  const previousFocus = document.activeElement
  const textarea = document.createElement('textarea')
  textarea.value = value
  textarea.setAttribute('readonly', '')
  textarea.style.position = 'fixed'
  textarea.style.top = '0'
  textarea.style.left = '0'
  textarea.style.opacity = '0'
  document.body.appendChild(textarea)
  try {
    textarea.focus({ preventScroll: true })
    textarea.select()
    textarea.setSelectionRange(0, value.length)
    if (!document.execCommand('copy')) throw new Error('Не удалось скопировать текст')
    return { mode: 'clipboard' }
  } finally {
    textarea.remove()
    if (previousFocus && typeof previousFocus.focus === 'function') {
      previousFocus.focus({ preventScroll: true })
    }
  }
}
