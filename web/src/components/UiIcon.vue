<template>
  <svg
    class="ui-icon"
    :width="size"
    :height="size"
    viewBox="0 0 16 16"
    :fill="name === 'star' && filled ? 'currentColor' : 'none'"
    stroke="currentColor"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <path v-if="name === 'arrow-left'" d="M13 8H3.5M7.5 4 3.5 8l4 4" />
    <path v-else-if="name === 'arrow-right'" d="M3 8h9.5M8.5 4l4 4-4 4" />
    <path v-else-if="name === 'arrow-up'" d="M8 13V3.5M4 7.5 8 3.5l4 4" />
    <path v-else-if="name === 'arrow-down'" d="M8 3v9.5M4 8.5l4 4 4-4" />
    <path v-else-if="name === 'chevron-left'" d="M10 3.5 5.5 8l4.5 4.5" />
    <path v-else-if="name === 'chevron-right'" d="M6 3.5 10.5 8 6 12.5" />
    <path v-else-if="name === 'chevron-down'" d="M3.5 6 8 10.5 12.5 6" />
    <path v-else-if="name === 'external-link'" d="M6.5 3.5H3.5v9h9v-3M9 3.5h3.5V7M7.5 8.5l5-5" />
    <path v-else-if="name === 'share'" d="M8 10.5V2M5 5l3-3 3 3M5 7H3v7h10V7h-2" />
    <template v-else-if="name === 'image'">
      <rect x="2" y="2.5" width="12" height="11" rx="1" />
      <circle cx="5.5" cy="6" r="1" />
      <path d="m2.5 12 3.5-3.5 2.5 2.5 2-2 3 3" />
    </template>
    <template v-else-if="name === 'search'">
      <circle cx="6.5" cy="6.5" r="5" />
      <path d="m10.2 10.2 4 4" />
    </template>
    <template v-else-if="name === 'copy'">
      <rect x="5.5" y="5.5" width="8" height="8" rx="1" />
      <path d="M10.5 5.5v-3h-8v8h3" />
    </template>
    <path v-else-if="name === 'download'" d="M8 2v8M4.5 6.5 8 10l3.5-3.5M2.5 11v3h11v-3" />
    <path v-else-if="name === 'close'" d="m3 3 10 10M13 3 3 13" />
    <path v-else-if="name === 'check'" d="M3.5 8.5 6.5 11.5 12.5 4.5" />
    <path v-else-if="name === 'star'" d="m8 2.2 1.8 3.6 4 .6-2.9 2.8.7 4L8 11.3 4.4 13.2l.7-4-2.9-2.8 4-.6L8 2.2Z" />
    <template v-else-if="name === 'ball'">
      <circle cx="8" cy="8" r="6" />
      <polygon points="8,5 10.4,6.7 9.5,9.5 6.5,9.5 5.6,6.7" fill="currentColor" stroke="none" />
      <path d="M8 5V2.2M10.4 6.7l2.9-.9M9.5 9.5l1.9 2.5M6.5 9.5l-1.9 2.5M5.6 6.7l-2.9-.9" stroke-width="1.2" />
    </template>
  </svg>
</template>

<script setup>
defineProps({
  name: { type: String, required: true },
  size: { type: [Number, String], default: 14 },
  strokeWidth: { type: [Number, String], default: 1.75 },
  filled: { type: Boolean, default: false },
})
</script>
