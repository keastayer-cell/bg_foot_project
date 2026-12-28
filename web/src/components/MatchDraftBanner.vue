<template>
  <div class="match-draft-banner" role="status">
    <div class="match-draft-copy">
      <strong>{{ title }}</strong>
      <span v-if="time">Сохранён на этом устройстве {{ time }}</span>
    </div>
    <div class="match-draft-actions">
      <button class="btn-primary" type="button" :disabled="disabled" @click="$emit('restore')">Восстановить черновик</button>
      <button class="btn-ghost" type="button" :disabled="disabled" @click="$emit('discard')">Сбросить</button>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  draft: { type: Object, required: true },
  title: { type: String, required: true },
  disabled: Boolean,
})
defineEmits(['restore', 'discard'])

const time = computed(() => new Intl.DateTimeFormat('ru-RU', {
  timeZone: 'Europe/Moscow',
  day: '2-digit',
  month: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
}).format(new Date(props.draft.savedAt)))

</script>

<style scoped>
.match-draft-banner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-block: 10px;
  padding: 12px;
  background: #fff5d5;
  border: 1px solid #c2c7d0;
  border-left: 4px solid #ffce26;
  border-radius: 0;
  color: #15171e;
  font-family: 'Golos Text', sans-serif;
  min-width: 0;
}
.match-draft-copy { display: grid; gap: 3px; min-width: 0; flex: 1 1 180px; }
.match-draft-copy strong { color: #15171e; font-size: .95rem; }
.match-draft-copy span { color: #565e6e; font-size: .82rem; }
.match-draft-actions { display: flex; flex-wrap: wrap; gap: 8px; }
.match-draft-actions button { min-height: 44px; border-radius: 4px; }
@media (max-width: 1000px) {
  .match-draft-actions { display: grid; grid-template-columns: minmax(0, 1fr) auto; width: 100%; }
  .match-draft-actions button { padding: 8px 10px; }
}
</style>
