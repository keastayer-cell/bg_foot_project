<template>
  <form v-for="tie in pending" :key="tie.id" class="shootout" @submit.prevent="save(tie, $event)">
    <strong>{{ tie.title }} · Пенальти</strong>
    <label>{{ tie.homeTeamName }} <input name="home" type="number" min="0" required /></label>
    <label>{{ tie.awayTeamName }} <input name="away" type="number" min="0" required /></label>
    <button type="submit" :disabled="saving">Сохранить</button>
    <span v-if="error?.id === tie.id" role="alert">{{ error.message }}</span>
  </form>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useAuth } from '../../store/auth'
import { useConfirmDialog } from '../../composables/useConfirmDialog'

const props = defineProps({ seasonId: [String, Number], ties: Array })
const emit = defineEmits(['saved'])
const { hasRole, authorizedApiRequest } = useAuth()
const { confirmAction } = useConfirmDialog()
const saving = ref(false)
const error = ref(null)
const pending = computed(() => hasRole('REFEREE') || hasRole('SUPER_ADMIN')
  ? (props.ties || []).filter(tie => tie.status === 'AWAITING_PENALTIES')
  : [])

async function save(tie, event) {
  if (saving.value) return
  const scores = new FormData(event.currentTarget)
  const homePenaltyScore = Number(scores.get('home'))
  const awayPenaltyScore = Number(scores.get('away'))
  if (homePenaltyScore === awayPenaltyScore) {
    error.value = { id: tie.id, message: 'Счёт серии не может быть равным.' }
    return
  }
  const winner = homePenaltyScore > awayPenaltyScore ? tie.homeTeamName : tie.awayTeamName
  error.value = null
  saving.value = true
  try {
    if (!await confirmAction({
      title: 'Подтвердить серию пенальти?',
      message: `${tie.homeTeamName} ${homePenaltyScore} — ${awayPenaltyScore} ${tie.awayTeamName}. Победитель — ${winner}.`,
      confirmLabel: 'Подтвердить результат',
      tone: 'primary',
    })) return
    await authorizedApiRequest(`/api/seasons/${props.seasonId}/playoff/ties/${tie.id}/winner`, {
      method: 'POST',
      body: JSON.stringify({ homePenaltyScore, awayPenaltyScore }),
    })
    emit('saved')
  } catch (cause) {
    error.value = { id: tie.id, message: cause.message }
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.shootout { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; padding: 16px; margin-bottom: 12px; border-radius: 12px; color: #fff; background: #20232d; }
.shootout label { display: flex; gap: 8px; align-items: center; }
.shootout input { width: 64px; padding: 8px; color: #171921; border-radius: 6px; background: #fff; }
.shootout button { margin-left: auto; border: 0; border-radius: 6px; background: #ffcf26; color: #171921; font-weight: 700; padding: 10px 14px; cursor: pointer; }
.shootout [role=alert] { flex-basis: 100%; color: #ffdf73; }
</style>
