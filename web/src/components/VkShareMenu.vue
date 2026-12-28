<template>
  <span ref="root" class="vk-share">
    <button
      ref="trigger"
      type="button"
      class="vk-share-trigger"
      aria-haspopup="menu"
      :aria-expanded="open"
      :aria-controls="open ? menuId : undefined"
      :aria-label="label ? 'Для ВК: ' + label : 'Для ВК'"
      :aria-busy="busy"
      @click="toggle"
      @keydown.down.prevent="openFromButton"
      @keydown.up.prevent="openFromButton($event, true)"
    >
      <UiIcon name="share" :size="16" />
      <span>Для ВК</span>
    </button>
  </span>
  <Teleport to="body">
    <div
      v-if="open"
      :id="menuId"
      ref="menu"
      class="vk-share-menu"
      role="menu"
      aria-label="Поделиться в ВК"
      :style="{ left: position.x + 'px', top: position.y + 'px', visibility: positioned ? 'visible' : 'hidden' }"
      @keydown="onMenuKeydown"
      @contextmenu.prevent
    >
      <button
        v-for="(action, index) in actions"
        :key="action.key"
        type="button"
        role="menuitem"
        tabindex="-1"
        class="vk-share-item"
        :class="{ 'vk-share-primary': index === 0 }"
        :disabled="busy"
        @click="run(action.key)"
      >
        <UiIcon :name="action.icon" :size="18" />
        <span>{{ action.label }}</span>
      </button>
    </div>
    <div class="vk-share-live" role="status" aria-live="polite" aria-atomic="true">
      <div v-if="sharedToast.owner === menuId && sharedToast.message" class="vk-share-toast" :class="{ 'vk-share-error': sharedToast.error }">{{ sharedToast.message }}</div>
    </div>
  </Teleport>
</template>

<script>
import { reactive } from 'vue'

let activeClose = null
let sequence = 0
let toastTimer = null
const sharedToast = reactive({ owner: '', message: '', error: false })
</script>

<script setup>
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import UiIcon from './UiIcon.vue'
import {
  renderStandingsCard, renderTourCard, renderMatchCard,
  formatStandingsVkText, formatTourVkText, formatMatchVkText,
} from '../utils/vkCardRenderer'
import { copyImageBlobToClipboard, copyTextToClipboard, downloadImageBlob, sanitizeVkFilename } from '../utils/vkClipboard'

const props = defineProps({
  type: { type: String, required: true, validator: value => ['standings', 'tour', 'match'].includes(value) },
  data: { type: Object, required: true },
  filename: { type: String, default: 'card' },
  label: { type: String, default: '' },
})

const exporters = {
  standings: { render: renderStandingsCard, format: formatStandingsVkText },
  tour: { render: renderTourCard, format: formatTourVkText },
  match: { render: renderMatchCard, format: formatMatchVkText },
}
const actions = [
  { key: 'copy', label: 'Скопировать картинку для ВК', icon: 'image' },
  { key: 'download', label: 'Скачать PNG', icon: 'download' },
  { key: 'text', label: 'Скопировать текст для ВК', icon: 'copy' },
]

const menuId = 'vk-share-menu-' + (++sequence)
const root = ref(null)
const trigger = ref(null)
const menu = ref(null)
const open = ref(false)
const positioned = ref(false)
const position = ref({ x: 0, y: 0 })
const busy = ref(false)
let returnFocus = null
let openSequence = 0
let disposed = false

function items() {
  return menu.value ? [...menu.value.querySelectorAll('[role="menuitem"]:not(:disabled)')] : []
}

function removeListeners() {
  document.removeEventListener('pointerdown', onOutside, true)
  document.removeEventListener('keydown', onDocumentKeydown)
  document.removeEventListener('focusin', onFocusIn)
  window.removeEventListener('scroll', onScroll, true)
  window.removeEventListener('resize', onResize)
}

function close(restoreFocus = false) {
  if (!open.value) return
  open.value = false
  positioned.value = false
  openSequence++
  removeListeners()
  if (activeClose === close) activeClose = null
  if (restoreFocus && returnFocus && returnFocus.isConnected && typeof returnFocus.focus === 'function') {
    returnFocus.focus({ preventScroll: true })
  }
}

function inside(target) {
  return target instanceof Node && Boolean(root.value?.contains(target) || menu.value?.contains(target))
}

function onOutside(event) {
  if (!inside(event.target)) close()
}

function onFocusIn(event) {
  if (!inside(event.target)) close()
}

function onDocumentKeydown(event) {
  if (event.key === 'Escape') {
    event.preventDefault()
    close(true)
  }
}

function onScroll(event) {
  if (menu.value && event.target === menu.value) return
  close()
}

function onResize() {
  close()
}

async function show(anchor, last = false) {
  if (activeClose && activeClose !== close) activeClose()
  const current = ++openSequence
  open.value = true
  activeClose = close
  removeListeners()
  document.addEventListener('pointerdown', onOutside, true)
  document.addEventListener('keydown', onDocumentKeydown)
  document.addEventListener('focusin', onFocusIn)
  window.addEventListener('scroll', onScroll, true)
  window.addEventListener('resize', onResize)
  await nextTick()
  if (!open.value || current !== openSequence || !menu.value) return

  const margin = 8
  const width = menu.value.offsetWidth
  const height = menu.value.offsetHeight
  const viewportWidth = document.documentElement.clientWidth || window.innerWidth
  const viewportHeight = window.innerHeight
  let x = anchor.x
  let y = anchor.y
  if (anchor.button) {
    x = anchor.right - width
    if (y + height > viewportHeight - margin && anchor.top - height - 6 >= margin) {
      y = anchor.top - height - 6
    }
  }
  position.value = {
    x: Math.max(margin, Math.min(x, viewportWidth - width - margin)),
    y: Math.max(margin, Math.min(y, viewportHeight - height - margin)),
  }
  positioned.value = true
  await nextTick()
  if (!open.value || current !== openSequence) return
  const list = items()
  const target = last ? list[list.length - 1] : list[0]
  if (target) target.focus({ preventScroll: true })
  else menu.value?.focus({ preventScroll: true })
}

function openFromButton(event, last = false) {
  if (!trigger.value) return
  returnFocus = trigger.value
  const bounds = trigger.value.getBoundingClientRect()
  show({ button: true, x: bounds.left, y: bounds.bottom + 6, right: bounds.right, top: bounds.top }, last)
}

function toggle(event) {
  if (open.value) close(true)
  else openFromButton(event)
}

function openContext(event) {
  const target = event.target instanceof Element ? event.target : event.target?.parentElement
  if (!target || target.closest('a, button, input, textarea, select')) return
  event.preventDefault()
  if (trigger.value && trigger.value.getClientRects().length) {
    returnFocus = trigger.value
  } else {
    const active = document.activeElement
    returnFocus = active && active !== document.body && !menu.value?.contains(active)
      ? active
      : event.currentTarget?.closest?.('[tabindex]') || target.closest('[tabindex]')
  }
  let x = event.clientX
  let y = event.clientY
  if (!x && !y) {
    const bounds = target.getBoundingClientRect()
    x = bounds.left + 12
    y = bounds.top + 12
  }
  show({ x, y })
}

function onMenuKeydown(event) {
  const list = items()
  const index = list.indexOf(document.activeElement)
  let next = -1
  if (event.key === 'ArrowDown') next = (index + 1) % list.length
  else if (event.key === 'ArrowUp') next = (index - 1 + list.length) % list.length
  else if (event.key === 'Home') next = 0
  else if (event.key === 'End') next = list.length - 1
  else if (event.key === 'Tab') {
    close(true)
    return
  }
  if (next >= 0 && list[next]) {
    event.preventDefault()
    list[next].focus({ preventScroll: true })
  }
}

function notify(message, error = false) {
  if (disposed) return
  clearTimeout(toastTimer)
  sharedToast.owner = menuId
  sharedToast.message = message
  sharedToast.error = error
  toastTimer = setTimeout(() => { sharedToast.message = '' }, 2500)
}

async function run(action) {
  if (busy.value) return
  busy.value = true
  close(true)
  const data = { ...props.data, url: props.data.url || window.location.href }
  const exporter = exporters[props.type]
  const filename = sanitizeVkFilename(props.filename)
  try {
    if (action === 'text') {
      await copyTextToClipboard(exporter.format(data))
      notify('Текст скопирован')
    } else if (action === 'download') {
      const blob = await exporter.render(data)
      downloadImageBlob(blob, filename)
      notify('PNG скачан')
    } else {
      const result = await copyImageBlobToClipboard(exporter.render(data), filename)
      if (result.mode === 'clipboard') {
        const mac = /Mac|iPhone|iPad|iPod/.test(navigator.platform || navigator.userAgent || '')
        notify('Картинка скопирована — вставьте в ВК (' + (mac ? 'Cmd+V' : 'Ctrl+V') + ')')
      } else {
        notify('Не удалось скопировать картинку — PNG скачан')
      }
    }
  } catch {
    notify(action === 'text' ? 'Не удалось скопировать текст' : 'Не удалось создать или сохранить картинку', true)
  } finally {
    busy.value = false
  }
}

watch(() => props.filename, () => close())

onBeforeUnmount(() => {
  disposed = true
  close()
  removeListeners()
  if (sharedToast.owner === menuId) {
    clearTimeout(toastTimer)
    sharedToast.message = ''
  }
})

defineExpose({ openContext })
</script>

<style scoped>
.vk-share {
  display: none;
  flex: none;
  align-items: center;
  vertical-align: middle;
}
@media (max-width: 768px), (hover: none) and (pointer: coarse) {
  .vk-share { display: inline-flex; }
}
.vk-share .vk-share-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  min-height: 36px;
  padding: 6px 12px;
  border: 1px solid var(--rule, #c2c7d0);
  border-radius: var(--control-radius, 3px);
  background: #fff;
  color: var(--ink, #15171e);
  font: 600 .8125rem/1.2 'Golos Text', sans-serif;
  white-space: nowrap;
  cursor: pointer;
}
.vk-share .vk-share-trigger:hover,
.vk-share .vk-share-trigger[aria-expanded='true'] {
  background: var(--ink, #15171e);
  border-color: var(--ink, #15171e);
  color: #fff;
}
.vk-share-menu {
  position: fixed;
  z-index: 10000;
  box-sizing: border-box;
  display: grid;
  gap: 2px;
  width: 292px;
  max-width: calc(100vw - 16px);
  max-height: calc(100vh - 16px);
  overflow-y: auto;
  padding: 5px;
  border: 1px solid var(--ink, #15171e);
  border-radius: var(--control-radius, 3px);
  background: #fff;
  color: var(--ink, #15171e);
  box-shadow: 0 8px 24px rgb(21 23 30 / 18%);
  text-align: left;
  font-family: 'Golos Text', sans-serif;
}
.vk-share-menu .vk-share-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-height: 44px;
  margin: 0;
  padding: 9px 12px;
  border: 0;
  border-radius: 2px;
  background: transparent;
  color: inherit;
  font: 500 .875rem/1.25 'Golos Text', sans-serif;
  text-align: left;
  cursor: pointer;
}
.vk-share-menu .vk-share-primary {
  background: var(--accent-bg, #fff5d5);
  font-weight: 600;
}
.vk-share-menu .vk-share-item:hover:not(:disabled),
.vk-share-menu .vk-share-item:focus-visible {
  background: var(--gold, #ffce26);
  color: var(--ink, #15171e);
}
.vk-share-trigger:focus-visible,
.vk-share-menu .vk-share-item:focus-visible {
  outline: 2px solid var(--brand, #263d75);
  outline-offset: -2px;
}
.vk-share-menu .vk-share-item:disabled {
  opacity: .55;
  cursor: default;
}
.vk-share svg {
  flex: none;
}
.vk-share-menu svg {
  flex: none;
}
.vk-share-live {
  position: fixed;
  z-index: 10001;
  left: 50%;
  bottom: 20px;
  transform: translateX(-50%);
  width: max-content;
  max-width: calc(100vw - 24px);
  pointer-events: none;
}
.vk-share-toast {
  box-sizing: border-box;
  padding: 11px 16px;
  border: 1px solid var(--ink, #15171e);
  border-left: 4px solid var(--gold, #ffce26);
  border-radius: var(--control-radius, 3px);
  background: var(--ink, #15171e);
  color: #fff;
  box-shadow: 0 6px 20px rgb(21 23 30 / 20%);
  font: 500 .875rem/1.35 'Golos Text', sans-serif;
  text-align: center;
}
.vk-share-error {
  border-left-color: #ff8a80;
}
@media (max-width: 1000px), (pointer: coarse) {
  .vk-share .vk-share-trigger { min-height: 44px; }
}
</style>
