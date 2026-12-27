<template>
  <div v-if="source" id="league-picker" ref="menu" class="league-picker" role="listbox" tabindex="-1"
    :aria-label="label" :aria-activedescendant="'pick-' + active"
    @keydown="navigate" @mousedown.prevent>
    <template v-for="item in items" :key="item.index">
      <div v-if="item.group" role="presentation" class="picker-group">{{ item.group }}</div>
      <div :id="'pick-' + item.index" role="option" :aria-selected="item.index === selected"
        :aria-disabled="item.disabled" :class="{ 'is-current': item.index === active }"
        @mousemove="!item.disabled && (active = item.index)" @click="choose(item.index)">
        <span>{{ item.label }}</span>
        <svg v-if="item.index === selected" viewBox="0 0 20 20" aria-hidden="true"><path d="m3 10 5 5 9-10" /></svg>
      </div>
    </template>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { useRoute } from 'vue-router'

// Keep the existing selects as form controls. A single desktop popup renders their options.
const menu = ref(null)
const source = shallowRef(null)
const items = shallowRef([])
const selected = ref(-1)
const active = ref(-1)
const label = ref('')
let prefix = ''
let lastTyped = 0

function control(target) {
  return target instanceof HTMLSelectElement && target.closest('.league-site.variant-4') &&
    !target.matches(':disabled') && !target.multiple && target.size <= 1
}

function close(restore = false) {
  const select = source.value
  if (!select) return
  source.value = null
  select.removeAttribute('aria-expanded')
  select.removeAttribute('aria-controls')
  if (restore) select.focus({ preventScroll: true })
}

function reveal() {
  const box = menu.value
  const row = box?.querySelector('#pick-' + active.value)
  if (!row) return
  if (row.offsetTop < box.scrollTop) box.scrollTop = row.offsetTop
  if (row.offsetTop + row.offsetHeight > box.scrollTop + box.clientHeight) {
    box.scrollTop = row.offsetTop + row.offsetHeight - box.clientHeight
  }
}

async function open(select) {
  const rect = select.getBoundingClientRect()
  label.value = select.getAttribute('aria-label') || select.labels?.[0]?.querySelector('span')?.textContent || 'Выбор значения'
  selected.value = select.selectedIndex
  items.value = Array.from(select.options).filter(option => !option.hidden && !option.parentElement.hidden).map(option => ({
    label: option.label,
    index: option.index,
    disabled: option.matches(':disabled'),
    group: option.parentElement instanceof HTMLOptGroupElement && !option.previousElementSibling ? option.parentElement.label : '',
    option,
  }))
  if (!items.value.length) return
  active.value = items.value.find(item => item.index === selected.value && !item.disabled)?.index
    ?? items.value.find(item => !item.disabled)?.index ?? -1
  prefix = ''
  source.value = select
  select.setAttribute('aria-expanded', 'true')
  select.setAttribute('aria-controls', 'league-picker')
  await nextTick()
  const box = menu.value
  if (!box || source.value !== select) return
  const below = window.innerHeight - rect.bottom - 14
  const above = rect.top - 14
  const width = Math.min(window.innerWidth - 24, Math.max(rect.width, 240))
  const up = below < Math.min(box.scrollHeight, 320) && above > below
  Object.assign(box.style, {
    width: width + 'px',
    left: Math.max(12, Math.min(rect.left, window.innerWidth - width - 12)) + 'px',
    top: up ? 'auto' : rect.bottom + 5 + 'px',
    bottom: up ? window.innerHeight - rect.top + 5 + 'px' : 'auto',
    maxHeight: Math.min(350, up ? above : below) + 'px',
  })
  box.focus({ preventScroll: true })
  reveal()
}

function choose(index) {
  const select = source.value
  const item = items.value.find(row => row.index === index)
  if (!select || !item || item.disabled) return
  close(true)
  if (select.selectedIndex === index || select.options[index] !== item.option || item.option.matches(':disabled')) return
  select.selectedIndex = index
  select.dispatchEvent(new Event('input', { bubbles: true }))
  select.dispatchEvent(new Event('change', { bubbles: true }))
}

function press(event) {
  if (menu.value?.contains(event.target)) return
  const previous = source.value
  close()
  if (event.button !== 0 || !control(event.target)) return
  event.preventDefault()
  event.target.focus({ preventScroll: true })
  if (previous !== event.target) open(event.target)
}

function start(event) {
  if (!control(event.target) || ![' ', 'Enter', 'ArrowDown', 'ArrowUp', 'F4'].includes(event.key)) return
  event.preventDefault()
  open(event.target)
}

function navigate(event) {
  const { key } = event
  if (key === 'Tab') return close(true)
  if (event.ctrlKey || event.metaKey) return
  event.preventDefault()
  event.stopPropagation()
  if (key === 'Escape') return close(true)
  if (key === 'Enter' || key === ' ') return choose(active.value)
  const enabled = items.value.filter(item => !item.disabled)
  if (!enabled.length) return
  const current = enabled.findIndex(item => item.index === active.value)
  let next = current
  if (key === 'ArrowDown') next++
  else if (key === 'ArrowUp') next--
  else if (key === 'Home') next = 0
  else if (key === 'End') next = enabled.length - 1
  else if (key === 'PageDown') next += 7
  else if (key === 'PageUp') next -= 7
  else if (key.length === 1) {
    const now = performance.now()
    prefix = (now - lastTyped < 700 ? prefix : '') + key.toLowerCase()
    lastTyped = now
    next = enabled.findIndex(item => item.label.toLowerCase().startsWith(prefix))
    if (next < 0) return
  }
  active.value = enabled[Math.min(enabled.length - 1, Math.max(0, next))].index
  reveal()
}

function dismiss(event) {
  if (source.value && event.target !== menu.value) close()
}

const route = useRoute()
watch(() => route.fullPath, () => close())
const events = { mousedown: press, keydown: start, scroll: dismiss, resize: dismiss, focusin: dismiss }
onMounted(() => {
  for (const [type, handler] of Object.entries(events)) window.addEventListener(type, handler, true)
})
onBeforeUnmount(() => {
  for (const [type, handler] of Object.entries(events)) window.removeEventListener(type, handler, true)
  close()
})
</script>

<style>
@media (min-width: 1001px) {
  .variant-4 .app-shell :is(.section-wrap,.context-desktop) select:not([multiple]) {
    appearance: none;
    cursor: pointer;
    background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 20 20'%3E%3Cpath d='m4 7 6 6 6-6' fill='none' stroke='%2315171e' stroke-width='1.8'/%3E%3C/svg%3E");
    background-position: right 12px center;
    background-size: 16px;
    background-repeat: no-repeat;
    padding-right: 38px;
    text-overflow: ellipsis;
  }
  .variant-4 .app-shell select[aria-expanded=true] { outline: 2px solid var(--ink); outline-offset: 0; }
  .variant-4 .app-shell .context-desktop select[aria-expanded=true] {
    outline: none;
    box-shadow: inset 0 -3px var(--gold);
  }
  .variant-4 .app-shell .section-wrap select:disabled { cursor: default; }
  .variant-4 .league-picker, .variant-4 .searchable-select .searchable-select-dropdown {
    border: 1px solid var(--rule);
    border-radius: 7px;
    background: white;
    padding: 5px;
    box-shadow: 0 10px 28px rgb(15 19 29 / 18%);
    color: var(--ink);
  }
  .variant-4 .league-picker {
    position: fixed;
    z-index: 3000;
    overflow-y: auto;
    outline: none;
    overscroll-behavior: contain;
    scrollbar-width: thin;
    scrollbar-color: #9da5b3 transparent;
  }
  .variant-4 .league-picker [role=option],
  .variant-4 .searchable-select .searchable-select-option {
    font: 500 .94rem/1.35 'Golos Preview', sans-serif;
    min-height: 42px;
    padding: 10px 12px;
    border: 0;
    border-radius: 4px;
    overflow-wrap: anywhere;
    color: var(--ink);
    background: white;
  }
  .variant-4 .league-picker [role=option] {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    cursor: pointer;
  }
  .variant-4 .league-picker [aria-selected=true],
  .variant-4 .searchable-select .searchable-select-option.is-selected {
    background: var(--accent-bg);
    font-weight: 650;
  }
  .variant-4 .league-picker [role=option].is-current,
  .variant-4 .searchable-select .searchable-select-option:hover:not(.is-disabled) {
    background: var(--night);
    color: white;
  }
  .variant-4 .league-picker svg { width: 18px; flex: none; fill: none; stroke: var(--ink); stroke-width: 2.2; }
  .variant-4 .league-picker .is-current svg { stroke: var(--gold); }
  .variant-4 .league-picker [aria-disabled=true] { color: var(--muted); cursor: default; }
  .variant-4 .league-picker .picker-group, .variant-4 .searchable-select .searchable-select-hint {
    padding: 8px 12px; font-size: .82rem; font-weight: 600; color: var(--muted);
  }
  .variant-4 .searchable-select .searchable-select-toggle { background: white; border-color: var(--rule); border-radius: 0 4px 4px 0; color: var(--ink); }
  .variant-4 .searchable-select .searchable-select-action-hint { color: var(--brand); }
  .variant-4 .searchable-select .searchable-select-option:hover .searchable-select-option-caption { color: white; }
}
</style>
