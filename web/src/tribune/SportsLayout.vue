<template>
  <slot v-if="compact" name="navigation" />
  <div class="sports-composition">
    <template v-if="compact">
      <slot v-if="panel === 'table'" name="standings" :compact="true" />
      <slot v-else name="matches" :compact="true" />
    </template>
    <template v-else-if="narrow || variant !== '1'">
      <slot name="matches" :compact="false" />
      <slot name="standings" :compact="false" />
    </template>
    <template v-else>
      <slot name="standings" :compact="false" />
      <slot name="matches" :compact="false" />
    </template>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

const props = defineProps({
  variant: { type: String, required: true },
  panel: { type: String, required: true },
})
const media = window.matchMedia('(max-width: 1000px)')
const narrow = ref(media.matches)
const compact = computed(() => narrow.value && props.variant === '4')

function updateLayout(event) {
  narrow.value = event.matches
}

onMounted(() => media.addEventListener('change', updateLayout))
onBeforeUnmount(() => media.removeEventListener('change', updateLayout))
</script>
