<template>
  <section :class="embedded ? 'team-rep-transfers-embedded' : 'section-wrap team-rep-page team-rep-transfers-page'">
    <article v-if="!embedded" class="card transfer-control-card">
      <header class="transfer-page-header">
        <div>
          <p class="admin-panel-kicker">Кабинет команды</p>
          <h2 class="section-title">Трансферное окно</h2>
          <p v-if="overview?.teamName" class="muted-text">{{ overview.teamName }}</p>
        </div>
        <div class="transfer-header-actions">
          <button v-if="hasRole('SUPER_ADMIN') || (hasRole('TEAM_REP') && hasTeamAccess())" class="btn-ghost" type="button" @click="router.push('/team-rep-dashboard')">К заявке сезона</button>
          <button class="btn-ghost" type="button" @click="loadSeasons" :disabled="seasonLoading || overviewLoading">Обновить данные</button>
        </div>
      </header>

      <UiState v-if="pageError" tone="error" title="Операция не выполнена" :message="pageError" />
      <UiState v-if="pageSuccess" tone="success" title="Готово" :message="pageSuccess" />

      <section class="transfer-context-card">
        <div class="transfer-context-layout">
          <label class="transfer-season-field"><span>Сезон</span><select v-model="selectedSeasonId" :disabled="seasonLoading || overviewLoading"><option value="">— выберите сезон —</option><option v-for="season in teamSeasons" :key="season.id" :value="String(season.id)">{{ season.name }}</option></select></label>
          <div class="transfer-window-state" :class="{ 'is-open': overview?.transferWindowOpen }"><span class="transfer-window-dot" aria-hidden="true"></span><div><strong>{{ overview ? (overview.transferWindowOpen ? 'Окно открыто' : 'Окно закрыто') : 'Выберите сезон' }}</strong><span v-if="overview?.transferWindowStartDate && overview?.transferWindowEndDate">{{ formatDateOnly(overview.transferWindowStartDate) }} — {{ formatDateOnly(overview.transferWindowEndDate) }}</span><span v-else>{{ overview ? 'Период не задан' : 'Для просмотра периода окна' }}</span></div></div>
          <button class="btn-primary" type="button" @click="openTransferRequestModal" :disabled="!canOpenTransferRequestModal">Создать трансфер</button>
        </div>
        <p v-if="overview && !canOpenTransferRequestModal" class="transfer-window-note">{{ overview.transferWindowOpen ? 'Лимит заявки достигнут — освободите место в составе.' : 'Новые заявки недоступны. История переходов доступна ниже.' }}</p>
      </section>
    </article>

    <article v-if="overview" class="card transfer-journal-card">
      <header class="transfer-step-heading transfer-journal-heading">
        <div><p class="admin-panel-kicker">Переходы игроков</p><h3>Заявки и история</h3></div>
        <span class="admin-step-count">{{ overview.totalElements }}</span>
      </header>


      <UiState v-if="overviewLoading" tone="loading" title="Загружаем трансферы" />
      <UiState v-else-if="!overview.requests.length" title="Трансферных заявок пока нет" message="Созданные заявки и история решений появятся здесь." />

      <div v-else class="transfer-journal" :class="{ 'is-readonly': !journalHasActions }">
        <div class="transfer-journal-columns" aria-hidden="true">
          <span>Игрок / переход</span><span>Статус</span><span v-if="journalHasActions">Действия</span>
        </div>
        <div class="transfer-journal-list">
          <article v-for="request in overview.requests" :key="request.id" class="transfer-journal-row">
            <div class="transfer-player-cell">
              <small>Игрок</small>
              <strong>{{ request.playerName }} <span v-if="request.playerGoalkeeper" class="goalkeeper-badge" aria-label="Вратарь" title="Вратарь">ВР</span></strong>

            </div>
            <div class="transfer-route-cell">
              <small>Переход</small>
              <span>{{ request.fromTeamName }}</span>
              <UiIcon name="arrow-right" :size="13" class="transfer-route-arrow" />
              <strong>{{ request.toTeamName }}</strong>
            </div>
            <div class="transfer-status-cell">
              <small>Статус</small>
              <span class="team-rep-season-chip" :class="statusChipClass(request.status)">{{ formatTransferStatus(request.status) }}</span>
            </div>
            <div class="transfer-row-actions">
              <small>Действия</small>
              <button v-if="request.canApprove" class="transfer-decision transfer-decision-approve" type="button" @click="processTransferAction(request.id, 'approve')" :disabled="transferActionLoadingKey === `approve:${request.id}` || overviewLoading">
                {{ transferActionLoadingKey === `approve:${request.id}` ? 'Сохраняем…' : 'Подтвердить' }}
              </button>
              <button v-if="request.canReject" class="transfer-decision transfer-decision-reject" type="button" @click="processTransferAction(request.id, 'reject')" :disabled="transferActionLoadingKey === `reject:${request.id}` || overviewLoading">
                {{ transferActionLoadingKey === `reject:${request.id}` ? 'Сохраняем…' : 'Отклонить' }}
              </button>
              <button v-if="request.canRevoke" class="transfer-decision transfer-decision-revoke" type="button" @click="processTransferAction(request.id, 'revoke')" :disabled="transferActionLoadingKey === `revoke:${request.id}` || overviewLoading">
                {{ transferActionLoadingKey === `revoke:${request.id}` ? 'Сохраняем…' : 'Отозвать' }}
              </button>

            </div>
            <details class="transfer-request-details"><summary>Подробности заявки · {{ formatDateOnly(request.requestedAt) }}</summary><dl><div><dt>Автор заявки</dt><dd>{{ request.requestedByName || '—' }}</dd></div><div v-if="request.requestComment"><dt>Комментарий</dt><dd>{{ request.requestComment }}</dd></div></dl></details>
          </article>
        </div>

        <div v-if="overview.totalPages > 1" class="pagination-bar">
          <button class="btn-ghost" type="button" @click="changeTransfersPage(overview.pageNumber - 1)" :disabled="overviewLoading || overview.pageNumber <= 0">Назад</button>
          <span class="muted-text">Страница {{ overview.pageNumber + 1 }} из {{ overview.totalPages }} · всего {{ overview.totalElements }}</span>
          <button class="btn-ghost" type="button" @click="changeTransfersPage(overview.pageNumber + 1)" :disabled="overviewLoading || overview.pageNumber + 1 >= overview.totalPages">Вперёд</button>
        </div>
      </div>
    </article>

    <div v-if="transferRequestModalOpen" class="modal-backdrop" @click.self="closeTransferRequestModal">
      <article class="card auth-modal transfer-create-modal">
        <header class="transfer-create-header">
          <div><p class="admin-panel-kicker">Новая заявка</p><h3 class="section-title">Создать трансфер</h3><p v-if="overview" class="muted-text">{{ overview.seasonName }}{{ overview.teamName ? ` · ${overview.teamName}` : '' }}</p></div>
          <button class="btn-ghost" type="button" @click="closeTransferRequestModal">Закрыть</button>
        </header>

        <div class="transfer-create-flow">
          <label v-if="overview?.privilegedAccess" class="transfer-create-step">
            <span class="transfer-create-step-label"><span><strong>Команда назначения</strong><small>Куда переходит игрок</small></span></span>
            <select v-model="targetTeamId" :disabled="!overview?.transferWindowOpen">
              <option value="">— выберите команду —</option>
              <option v-for="team in availableTargetTeams" :key="team.id" :value="String(team.id)">{{ team.name }}</option>
            </select>
          </label>

          <label class="transfer-create-step">
            <span class="transfer-create-step-label"><span><strong>Исходная команда</strong><small>Откуда забираем игрока</small></span></span>
            <select v-model="sourceTeamId" :disabled="!canPickSourceTeam">
              <option value="">{{ canPickSourceTeam ? '— выберите команду —' : 'Сначала выберите команду назначения' }}</option>
              <option v-for="team in availableSourceTeams" :key="team.id" :value="String(team.id)">{{ team.name }}</option>
            </select>
          </label>

          <label class="transfer-create-step">
            <span class="transfer-create-step-label"><span><strong>Игрок</strong><small>Кандидат из состава исходной команды</small></span></span>
            <SearchableSelect
              :key="`transfer-player-${selectedSeasonId}-${sourceTeamId}-${candidateOptions.length}`"
              v-model="selectedPlayerId"
              :options="candidateOptions"
              placeholder="Выберите игрока"
              search-placeholder="Начните вводить ФИО игрока"
              empty-text="Подходящий игрок не найден"
              :disabled="!canPickSourceTeam || !sourceTeamId || candidatesLoading"
            />
          </label>

          <label class="transfer-create-step transfer-create-comment">
            <span class="transfer-create-step-label"><span><strong>Комментарий</strong><small>Необязательное пояснение к заявке</small></span></span>
            <textarea v-model.trim="requestComment" rows="3" placeholder="Добавьте пояснение при необходимости"></textarea>
          </label>
        </div>

        <div class="transfer-create-summary" :class="{ 'is-ready': canSubmitTransferRequest }">
          <div><small>Будет создан переход</small><strong>{{ transferDraftLabel }}</strong></div>
          <button class="btn-primary" type="button" @click="submitTransferRequest" :disabled="!canSubmitTransferRequest || createLoading">{{ createLoading ? 'Отправляем…' : 'Отправить заявку' }}</button>
        </div>

        <p v-if="!overview?.transferWindowOpen" class="transfer-create-warning">Создание заявок недоступно: сезон не активен или трансферное окно закрыто.</p>
        <p v-else-if="!overview?.privilegedAccess && overview?.maxRosterSize && overview.selectedPlayersCount >= overview.maxRosterSize" class="transfer-create-warning">Лимит заявки достигнут. Сначала освободите место в составе.</p>
      </article>
    </div>
  </section>
</template>

<script setup>
import UiIcon from '../components/UiIcon.vue'
import { computed, onMounted, ref, watch, watchEffect } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SearchableSelect from '../components/SearchableSelect.vue'
import UiState from '../components/UiState.vue'
import { useConfirmDialog } from '../composables/useConfirmDialog'
import { useAuth } from '../store/auth'
import { createTeamRepTransfersApi } from '../api/teamRepTransfers'

defineProps({
  embedded: {
    type: Boolean,
    default: false,
  },
})

const { isAuthenticated, hasRole, hasTeamAccess, loadCurrentUser, authorizedApiRequest } = useAuth()
const { confirmAction } = useConfirmDialog()
const transfersApi = createTeamRepTransfersApi(authorizedApiRequest)
const router = useRouter()
const route = useRoute()
const pageSize = 20

const teamSeasons = ref([])
const selectedSeasonId = ref('')
const overview = ref(null)
const seasonLoading = ref(false)
const overviewLoading = ref(false)
const candidatesLoading = ref(false)
const createLoading = ref(false)
const transferActionLoadingKey = ref('')
const pageError = ref('')
const pageSuccess = ref('')
const sourceTeamId = ref('')
const targetTeamId = ref('')
const selectedPlayerId = ref('')
const requestComment = ref('')
const candidates = ref([])
const transferRequestModalOpen = ref(false)

const journalHasActions = computed(() => overview.value?.requests?.some(request => request.canApprove || request.canReject || request.canRevoke))

const isPrivilegedTransferManager = computed(() => hasRole('SUPER_ADMIN') || hasRole('REFEREE'))
const canManageTransfers = computed(() => isAuthenticated.value && (isPrivilegedTransferManager.value || (hasRole('TEAM_REP') && hasTeamAccess('canEditApplication'))))

const availableTargetTeams = computed(() => overview.value?.targetTeams || [])
const resolvedTargetTeamId = computed(() => {
  if (overview.value?.privilegedAccess) {
    return targetTeamId.value
  }
  return overview.value?.teamId ? String(overview.value.teamId) : ''
})

const availableSourceTeams = computed(() => {
  const teams = overview.value?.sourceTeams || []
  if (!overview.value?.privilegedAccess || !resolvedTargetTeamId.value) {
    return teams
  }
  return teams.filter((team) => String(team.id) !== String(resolvedTargetTeamId.value))
})

const candidateOptions = computed(() => {
  return candidates.value.map((player) => ({
    value: String(player.id),
    label: player.fullName,
    keywords: `${player.fullName || ''} ${player.residence || ''}`,
  }))
})

const canOpenTransferRequestModal = computed(() => {
  if (!overview.value) {
    return false
  }
  if (!overview.value.transferWindowOpen) {
    return false
  }
  if (!overview.value.privilegedAccess && overview.value.maxRosterSize && overview.value.selectedPlayersCount >= overview.value.maxRosterSize) {
    return false
  }
  return true
})

const canPickSourceTeam = computed(() => {
  return canOpenTransferRequestModal.value && Boolean(resolvedTargetTeamId.value)
})

const canSubmitTransferRequest = computed(() => {
  return canPickSourceTeam.value && sourceTeamId.value && selectedPlayerId.value
})



const selectedSourceTeam = computed(() => availableSourceTeams.value.find(
  (team) => String(team.id) === String(sourceTeamId.value)
) || null)

const selectedTargetTeam = computed(() => availableTargetTeams.value.find(
  (team) => String(team.id) === String(resolvedTargetTeamId.value)
) || null)

const selectedTransferPlayer = computed(() => candidates.value.find(
  (player) => String(player.id) === String(selectedPlayerId.value)
) || null)

const transferDraftLabel = computed(() => {
  if (!selectedSourceTeam.value && !selectedTargetTeam.value) return 'Заполните направление и выберите игрока'
  const playerName = selectedTransferPlayer.value?.fullName || 'Игрок не выбран'
  const fromTeam = selectedSourceTeam.value?.name || 'Исходная команда'
  const toTeam = selectedTargetTeam.value?.name || overview.value?.teamName || 'Команда назначения'
  return `${playerName}: ${fromTeam} → ${toTeam}`
})

watchEffect(() => {
  if (canManageTransfers.value) {
    return
  }
  router.replace('/')
})

onMounted(async () => {
  await loadCurrentUser().catch(() => null)
  if (canManageTransfers.value) {
    await loadSeasons()
  }
})

watch(selectedSeasonId, async (seasonId) => {
  overviewRequest++
  overviewLoading.value = false
  overview.value = null
  pageError.value = ''
  pageSuccess.value = ''
  resetTransferDraft()
  targetTeamId.value = ''

  if (!seasonId) {
    return
  }

  await loadOverview(seasonId, 0)
})

watch(() => route.query.season, (seasonId) => {
  const requestedSeasonId = String(seasonId || '')
  if (requestedSeasonId && teamSeasons.value.some((season) => String(season.id) === requestedSeasonId)) {
    selectedSeasonId.value = requestedSeasonId
  }
})

watch([sourceTeamId, resolvedTargetTeamId], async ([teamId, currentTargetTeamId]) => {
  selectedPlayerId.value = ''
  candidates.value = []
  candidatesLoading.value = false
  if (!selectedSeasonId.value || !teamId || !currentTargetTeamId || !canOpenTransferRequestModal.value || !transferRequestModalOpen.value) {
    return
  }
  await loadCandidates(selectedSeasonId.value, teamId, currentTargetTeamId)
})

async function loadSeasons() {
  seasonLoading.value = true
  pageError.value = ''

  try {
    const payload = await transfersApi.getSeasons(isPrivilegedTransferManager.value)
    teamSeasons.value = Array.isArray(payload) ? payload : []
    if (selectedSeasonId.value) {
      const stillExists = teamSeasons.value.some((season) => String(season.id) === String(selectedSeasonId.value))
      if (!stillExists) {
        selectedSeasonId.value = ''
      }
    }
    const requestedSeasonId = String(route.query.season || '')
    if (!selectedSeasonId.value && teamSeasons.value.some((season) => String(season.id) === requestedSeasonId)) {
      selectedSeasonId.value = requestedSeasonId
    } else if (selectedSeasonId.value) {
      await loadOverview(selectedSeasonId.value)
    }
  } catch (error) {
    pageError.value = error.message || 'Не удалось загрузить сезоны.'
  } finally {
    seasonLoading.value = false
  }
}

let overviewRequest = 0
async function loadOverview(seasonId, pageNum = 0) {
  const request = ++overviewRequest
  overviewLoading.value = true
  pageError.value = ''

  try {
    const payload = await transfersApi.getOverview(seasonId, pageNum, pageSize)
    if (request !== overviewRequest) return
    overview.value = payload
    if (overview.value?.privilegedAccess) {
      const exists = (overview.value.targetTeams || []).some((team) => String(team.id) === String(targetTeamId.value))
      if (!exists) {
        targetTeamId.value = ''
      }
    } else {
      targetTeamId.value = overview.value?.teamId ? String(overview.value.teamId) : ''
    }
  } catch (error) {
    if (request === overviewRequest) pageError.value = error.message || 'Не удалось загрузить трансферы сезона.'
  } finally {
    if (request === overviewRequest) overviewLoading.value = false
  }
}

function resetTransferDraft() {
  targetTeamId.value = overview.value?.privilegedAccess ? '' : (overview.value?.teamId ? String(overview.value.teamId) : '')
  sourceTeamId.value = ''
  selectedPlayerId.value = ''
  requestComment.value = ''
  candidates.value = []
}

function openTransferRequestModal() {
  if (!selectedSeasonId.value) {
    pageError.value = 'Сначала выберите сезон.'
    return
  }
  if (!canOpenTransferRequestModal.value) {
    return
  }
  transferRequestModalOpen.value = true
}

function closeTransferRequestModal() {
  transferRequestModalOpen.value = false
  resetTransferDraft()
}

async function changeTransfersPage(pageNum) {
  if (!selectedSeasonId.value) return
  if (pageNum < 0) return
  if (overview.value?.totalPages && pageNum >= overview.value.totalPages) return
  await loadOverview(selectedSeasonId.value, pageNum)
}

async function loadCandidates(seasonId, teamId, currentTargetTeamId) {
  const current = () => seasonId === selectedSeasonId.value && teamId === sourceTeamId.value && currentTargetTeamId === resolvedTargetTeamId.value
  candidatesLoading.value = true
  pageError.value = ''

  try {
    const payload = await transfersApi.getCandidates(seasonId, teamId, currentTargetTeamId)
    if (!current()) return
    candidates.value = Array.isArray(payload) ? payload : []
  } catch (error) {
    if (current()) pageError.value = error.message || 'Не удалось загрузить список игроков для трансфера.'
  } finally {
    if (current()) candidatesLoading.value = false
  }
}

async function submitTransferRequest() {
  if (!canSubmitTransferRequest.value || !selectedSeasonId.value) {
    pageError.value = 'Сначала выберите команду-источник и игрока.'
    return
  }

  createLoading.value = true
  pageError.value = ''
  pageSuccess.value = ''

  try {
    await transfersApi.create(selectedSeasonId.value, {
      fromTeamId: Number(sourceTeamId.value),
      toTeamId: Number(resolvedTargetTeamId.value),
      playerId: Number(selectedPlayerId.value),
      requestComment: requestComment.value || null,
    })
    pageSuccess.value = 'Трансферная заявка отправлена.'
    closeTransferRequestModal()
    await loadSeasons()
    await loadOverview(selectedSeasonId.value, 0)
  } catch (error) {
    pageError.value = error.message || 'Не удалось создать трансферную заявку.'
  } finally {
    createLoading.value = false
  }
}

async function processTransferAction(requestId, action) {
  if (!selectedSeasonId.value || !requestId) {
    return
  }

  const request = overview.value?.requests?.find((item) => String(item.id) === String(requestId))
  const actionCopy = {
    approve: {
      title: 'Подтвердить трансфер?',
      message: `${request?.playerName || 'Игрок'} перейдет из «${request?.fromTeamName || 'исходной команды'}» в «${request?.toTeamName || 'новую команду'}».`,
      confirmLabel: 'Подтвердить трансфер',
      tone: 'warning',
    },
    reject: {
      title: 'Отклонить трансфер?',
      message: `Заявка на переход игрока ${request?.playerName || ''} будет закрыта без изменения состава.`,
      confirmLabel: 'Отклонить',
    },
    revoke: {
      title: 'Отозвать трансфер?',
      message: 'Если переход уже подтвержден, игрок будет возвращен в исходную команду.',
      confirmLabel: 'Отозвать трансфер',
    },
  }[action]
  const accepted = await confirmAction(actionCopy)
  if (!accepted) return

  transferActionLoadingKey.value = `${action}:${requestId}`
  pageError.value = ''
  pageSuccess.value = ''

  try {
    await transfersApi.process(requestId, action)
    if (action === 'approve') {
      pageSuccess.value = 'Трансфер подтвержден.'
    } else if (action === 'reject') {
      pageSuccess.value = 'Трансфер отклонен.'
    } else {
      pageSuccess.value = 'Трансфер отозван. Если переход уже был подтвержден, игрок возвращен в исходную команду.'
    }
    await loadOverview(selectedSeasonId.value, 0)
  } catch (error) {
    if (action === 'approve') {
      pageError.value = error.message || 'Не удалось подтвердить трансфер.'
    } else if (action === 'reject') {
      pageError.value = error.message || 'Не удалось отклонить трансфер.'
    } else {
      pageError.value = error.message || 'Не удалось отозвать трансфер.'
    }
  } finally {
    transferActionLoadingKey.value = ''
  }
}

function formatTransferStatus(status) {
  if (status === 'PENDING') return 'Трансфер запрошен'
  if (status === 'APPROVED') return 'Трансфер одобрен'
  if (status === 'REJECTED') return 'Трансфер отклонен'
  if (status === 'REVOKED') return 'Трансфер отозван'
  return status || '—'
}

function statusChipClass(status) {
  if (status === 'APPROVED') return 'team-rep-season-chip-open'
  if (status === 'REJECTED') return 'team-rep-season-chip-closed'
  if (status === 'REVOKED') return 'team-rep-season-chip-muted'
  return ''
}

function formatDateOnly(value) {
  if (!value) return '-'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '-'
  return new Intl.DateTimeFormat('ru-RU', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  }).format(date)
}

</script>

<style scoped>
.team-rep-transfers-page {
  display: grid;
  gap: 16px;
}

.team-rep-transfers-embedded {
  display: grid;
  gap: 16px;
}

.team-rep-transfer-badges {
  margin-top: 12px;
}

.team-rep-transfer-form textarea,
.team-rep-transfer-actions textarea {
  width: 100%;
  min-height: 88px;
}

.team-rep-transfer-list {
  display: grid;
  gap: 8px;
}

.team-rep-transfer-list-head,
.team-rep-transfer-row {
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 1.15fr) minmax(0, 1.05fr) 140px 180px minmax(240px, 1.15fr);
  align-items: center;
}

.team-rep-transfer-list-head {
  display: grid;
  gap: 12px;
  margin-top: 18px;
  padding: 0 14px 6px;
  color: rgba(241, 244, 255, 0.88);
  font-size: 0.98rem;
  font-weight: 700;
  line-height: 1.2;
}

.team-rep-transfer-item {
  display: grid;
  padding: 12px 14px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.transfer-cell {
  min-width: 0;
  display: block;
}

.transfer-line {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex-wrap: wrap;
}

.transfer-team {
  display: block;
  color: var(--text);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.transfer-player {
  display: block;
  font-weight: 600;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.transfer-status-wrap {
  display: flex;
  justify-content: flex-start;
  min-width: 0;
}

.transfer-status-wrap .team-rep-season-chip {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.transfer-action-cell {
  display: grid;
  grid-template-columns: repeat(3, minmax(58px, 72px));
  justify-content: start;
  align-items: center;
  gap: 8px;
}

.transfer-action-slot {
  display: flex;
}

.transfer-action-slot-left {
  justify-content: flex-start;
}

.transfer-action-slot-center {
  justify-content: center;
}

.transfer-action-slot-right {
  justify-content: flex-end;
}

.transfer-action-btn {
  min-width: 58px;
  height: 42px;
  padding: 0 14px;
  border: 1px solid transparent;
  border-radius: 12px;
  font-size: 0.95rem;
  font-weight: 800;
  letter-spacing: 0.02em;
  color: #fff;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.14);
}

.transfer-action-placeholder {
  display: inline-block;
  width: 58px;
  height: 42px;
}

.transfer-action-btn:disabled {
  opacity: 0.65;
  cursor: wait;
}

.transfer-action-btn-approve {
  background: linear-gradient(180deg, #5ef0a0 0%, #30cf77 100%);
  border-color: rgba(65, 214, 131, 0.6);
  color: #062b17;
}

.transfer-action-btn-reject {
  background: linear-gradient(180deg, #ffb14f 0%, #ee7c1f 100%);
  border-color: rgba(255, 160, 66, 0.65);
  color: #331500;
}

.transfer-action-btn-revoke {
  background: linear-gradient(180deg, #e35b74 0%, #bb324e 100%);
  border-color: rgba(214, 73, 103, 0.65);
}

.team-rep-season-chip-muted {
  background: rgba(135, 145, 170, 0.16);
  border-color: rgba(135, 145, 170, 0.4);
  color: rgba(231, 236, 255, 0.82);
}

.transfer-request-date {
  color: rgba(231, 236, 255, 0.78);
  font-size: 0.9rem;
  white-space: nowrap;
}

.pagination-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-top: 14px;
  flex-wrap: wrap;
}

@media (max-width: 640px) {
  .team-rep-transfer-list-head {
    display: none;
  }

  .team-rep-transfer-row {
    grid-template-columns: 1fr;
    gap: 8px;
  }

  .transfer-team,
  .transfer-player,
  .transfer-request-date {
    white-space: normal;
    overflow: visible;
    text-overflow: clip;
  }

  .transfer-status-wrap {
    justify-content: flex-start;
  }

  .transfer-action-cell {
    grid-template-columns: 1fr;
    width: 100%;
  }

  .transfer-action-slot,
  .transfer-action-slot-left,
  .transfer-action-slot-center,
  .transfer-action-slot-right {
    justify-content: stretch;
  }

  .transfer-action-btn,
  .transfer-action-placeholder {
    width: 100%;
    min-width: 0;
  }

  .team-rep-card-head > .actions-row {
    width: 100%;
  }

  .team-rep-card-head > .actions-row > * {
    width: 100%;
  }

  .pagination-bar > * {
    width: 100%;
  }
}

.transfer-control-card,
.transfer-journal-card {
  display: grid;
  gap: 18px;
}

.transfer-page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  padding-bottom: 17px;
  border-bottom: 1px solid rgba(124, 163, 255, .14);
}

.transfer-page-header .section-title,
.transfer-page-header .muted-text { margin: 0; }
.transfer-page-header .section-title { margin-top: 5px; }
.transfer-page-header .muted-text { margin-top: 7px; }

.transfer-header-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.transfer-context-card {
  display: grid;
  gap: 16px;
  padding: 18px;
  border: 1px solid rgba(124, 163, 255, .17);
  border-radius: 14px;
  background: rgba(7, 13, 32, .38);
}

.transfer-step-heading {
  display: flex;
  align-items: flex-start;
  gap: 11px;
  padding-bottom: 14px;
  border-bottom: 1px solid rgba(124, 163, 255, .14);
}

.transfer-step-heading > div { min-width: 0; }
.transfer-step-heading h3,
.transfer-step-heading p { margin: 0; }
.transfer-step-heading h3 { font-size: .96rem; }
.transfer-step-heading p { margin-top: 4px; color: var(--muted); font-size: .76rem; }

.transfer-context-layout {
  display: grid;
  grid-template-columns: minmax(260px, .72fr) minmax(0, 1.28fr);
  gap: 14px;
  align-items: end;
}

.transfer-season-field {
  display: grid;
  gap: 8px;
}

.transfer-season-field > span {
  color: var(--muted);
  font-size: .72rem;
  font-weight: 700;
}

.transfer-context-metrics,
.transfer-journal-summary {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  overflow: hidden;
  border: 1px solid rgba(124, 163, 255, .14);
  border-radius: 10px;
  background: rgba(124, 163, 255, .035);
}

.transfer-context-metrics > div,
.transfer-journal-summary > div {
  display: grid;
  gap: 4px;
  min-width: 0;
  padding: 11px 13px;
  border-right: 1px solid rgba(124, 163, 255, .12);
}

.transfer-context-metrics > div:last-child,
.transfer-journal-summary > div:last-child { border-right: 0; }
.transfer-context-metrics small,
.transfer-journal-summary small { color: var(--muted); font-size: .66rem; }
.transfer-context-metrics strong,
.transfer-journal-summary strong { overflow: hidden; font-size: .78rem; text-overflow: ellipsis; white-space: nowrap; }
.transfer-context-metrics .is-open strong { color: var(--brand); }
.transfer-context-metrics .is-closed strong { color: #ff8da2; }

.transfer-context-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-top: 14px;
  border-top: 1px solid rgba(124, 163, 255, .14);
}

.transfer-context-footer p {
  margin: 0;
  color: var(--muted);
  font-size: .72rem;
}

.transfer-journal-heading .admin-step-count { margin-left: auto; }
.transfer-journal-summary { margin-top: -2px; }
.transfer-journal-summary strong { color: var(--text); font-size: 1rem; }

.transfer-journal {
  min-width: 0;
}

.transfer-journal-columns,
.transfer-journal-row {
  display: grid;
  grid-template-columns: minmax(170px, 1.05fr) minmax(250px, 1.5fr) minmax(130px, .75fr) minmax(165px, .9fr) minmax(260px, 1.25fr);
  gap: 12px;
  align-items: center;
}

.transfer-journal-columns {
  padding: 0 13px 8px;
  color: var(--muted);
  font-size: .68rem;
  font-weight: 800;
  letter-spacing: .04em;
  text-transform: uppercase;
}

.transfer-journal-list {
  display: grid;
  gap: 8px;
}

.transfer-journal-row {
  padding: 13px;
  border: 1px solid rgba(124, 163, 255, .15);
  border-radius: 12px;
  background: rgba(7, 13, 32, .34);
}

.transfer-journal-row small {
  display: none;
  color: var(--muted);
  font-size: .64rem;
  font-weight: 700;
  text-transform: uppercase;
}

.transfer-player-cell,
.transfer-date-cell,
.transfer-status-cell {
  display: grid;
  gap: 4px;
  min-width: 0;
}

.transfer-player-cell strong,
.transfer-player-cell > span,
.transfer-date-cell strong,
.transfer-date-cell > span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.transfer-player-cell strong { font-size: .78rem; }
.transfer-player-cell > span,
.transfer-date-cell > span { color: var(--muted); font-size: .67rem; }
.transfer-date-cell strong { font-size: .74rem; }

.transfer-route-cell {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.transfer-route-cell > span,
.transfer-route-cell > strong {
  overflow: hidden;
  font-size: .74rem;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.transfer-route-cell > span { color: var(--muted); }
.transfer-route-cell > b { color: var(--brand); font-size: .85rem; }
.transfer-status-cell .team-rep-season-chip { justify-self: start; max-width: 100%; }

.transfer-row-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.transfer-decision {
  min-height: 32px;
  padding: 6px 9px;
  border: 1px solid transparent;
  border-radius: 8px;
  font-size: .66rem;
  font-weight: 800;
  cursor: pointer;
}

.transfer-decision:disabled { opacity: .55; cursor: wait; }
.transfer-decision-approve { border-color: rgba(97, 232, 162, .35); background: rgba(97, 232, 162, .13); color: var(--brand); }
.transfer-decision-reject { border-color: rgba(255, 177, 79, .35); background: rgba(255, 177, 79, .1); color: #ffb86a; }
.transfer-decision-revoke { border-color: rgba(227, 91, 116, .36); background: rgba(227, 91, 116, .11); color: #ff8da2; }
.transfer-no-actions { color: var(--muted); font-size: .68rem; }

.transfer-create-modal {
  width: min(880px, calc(100vw - 32px));
  max-width: 880px;
  max-height: calc(100vh - 40px);
  overflow-y: auto;
}

.transfer-create-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 15px;
  border-bottom: 1px solid rgba(124, 163, 255, .14);
}

.transfer-create-header .section-title,
.transfer-create-header .muted-text { margin: 0; }
.transfer-create-header .section-title { margin-top: 4px; }
.transfer-create-header .muted-text { margin-top: 5px; }

.transfer-create-flow {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-top: 16px;
}

.transfer-create-step {
  display: grid;
  align-content: start;
  gap: 12px;
  min-width: 0;
  padding: 14px;
  border: 1px solid rgba(124, 163, 255, .15);
  border-radius: 11px;
  background: rgba(7, 13, 32, .38);
}

.transfer-create-step-label {
  display: flex;
  align-items: flex-start;
  gap: 9px;
}

.transfer-create-step-label > b {
  color: var(--brand);
  font-size: .68rem;
}

.transfer-create-step-label > span {
  display: grid;
  gap: 3px;
}

.transfer-create-step-label strong { font-size: .76rem; }
.transfer-create-step-label small { color: var(--muted); font-size: .66rem; }
.transfer-create-step textarea { width: 100%; min-height: 82px; }

.transfer-create-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 12px;
  padding: 14px;
  border: 1px solid rgba(124, 163, 255, .15);
  border-radius: 11px;
  background: rgba(7, 13, 32, .38);
}

.transfer-create-summary.is-ready { border-color: rgba(97, 232, 162, .3); background: rgba(97, 232, 162, .055); }
.transfer-create-summary > div { display: grid; gap: 4px; min-width: 0; }
.transfer-create-summary small { color: var(--muted); font-size: .66rem; }
.transfer-create-summary strong { overflow: hidden; font-size: .76rem; text-overflow: ellipsis; white-space: nowrap; }

.transfer-create-warning {
  margin: 12px 0 0;
  padding: 11px 13px;
  border: 1px solid rgba(255, 177, 79, .24);
  border-radius: 9px;
  background: rgba(255, 177, 79, .07);
  color: #ffc17a;
  font-size: .7rem;
}

@media (max-width: 1080px) {
  .transfer-journal-columns { display: none; }
  .transfer-journal-row { grid-template-columns: repeat(2, minmax(0, 1fr)); align-items: start; }
  .transfer-journal-row small { display: block; }
  .transfer-route-cell { grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr); }
  .transfer-route-cell > small { grid-column: 1 / -1; }
  .transfer-row-actions { align-items: center; grid-column: 1 / -1; padding-top: 10px; border-top: 1px solid rgba(124, 163, 255, .12); }
  .transfer-row-actions > small { width: 100%; }
}

@media (max-width: 760px) {
  .transfer-page-header,
  .transfer-context-footer,
  .transfer-create-header,
  .transfer-create-summary { align-items: stretch; flex-direction: column; }
  .transfer-header-actions { justify-content: flex-start; }
  .transfer-context-layout,
  .transfer-create-flow { grid-template-columns: 1fr; }
  .transfer-context-metrics,
  .transfer-journal-summary { grid-template-columns: 1fr; }
  .transfer-context-metrics > div,
  .transfer-journal-summary > div { border-right: 0; border-bottom: 1px solid rgba(124, 163, 255, .12); }
  .transfer-context-metrics > div:last-child,
  .transfer-journal-summary > div:last-child { border-bottom: 0; }
  .transfer-context-footer .btn-primary,
  .transfer-create-summary .btn-primary { width: 100%; }
}

@media (max-width: 560px) {
  .transfer-journal-row { grid-template-columns: 1fr; }
  .transfer-row-actions { grid-column: 1; }
  .transfer-decision { flex: 1 1 120px; }
  .transfer-route-cell > span,
  .transfer-route-cell > strong { white-space: normal; }
}

/* Общая композиция страницы совпадает с публичными каталогами. */
.team-rep-transfers-page {
  gap: 14px;
}

.team-rep-transfers-page .transfer-control-card {
  gap: 0;
  padding: 0;
  overflow: hidden;
  border-color: rgba(124, 163, 255, .18);
  border-radius: 14px;
  background: linear-gradient(120deg, rgba(23, 35, 70, .8), rgba(10, 17, 39, .9));
}

.team-rep-transfers-page .transfer-page-header {
  align-items: center;
  padding: 22px 24px;
  border-bottom-color: rgba(124, 163, 255, .16);
}

.team-rep-transfers-page .transfer-page-header .section-title {
  font-size: 1.5rem;
}

.team-rep-transfers-page .transfer-page-header .muted-text {
  max-width: 620px;
  font-size: .76rem;
  line-height: 1.5;
}

.team-rep-transfers-page .transfer-context-card {
  gap: 14px;
  padding: 16px 20px 18px;
  border: 0;
  border-radius: 0;
  background: rgba(7, 13, 32, .32);
}

.team-rep-transfers-page .transfer-step-heading {
  align-items: center;
  padding: 0;
  border: 0;
}

.team-rep-transfers-page .transfer-step-heading h3 {
  font-size: .86rem;
}

.team-rep-transfers-page .transfer-step-heading p {
  font-size: .7rem;
}

.team-rep-transfers-page .transfer-context-layout {
  grid-template-columns: minmax(240px, .72fr) minmax(0, 1.28fr);
  align-items: stretch;
}

.team-rep-transfers-page .transfer-season-field > span,
.team-rep-transfers-page .transfer-context-metrics small {
  font-size: .65rem;
}

.team-rep-transfers-page .transfer-season-field select {
  height: 42px;
  font-size: .76rem;
}

.team-rep-transfers-page .transfer-context-metrics {
  border-radius: 9px;
  background: rgba(9, 16, 36, .62);
}

.team-rep-transfers-page .transfer-context-metrics > div {
  justify-content: center;
  padding: 9px 13px;
}

.team-rep-transfers-page .transfer-context-metrics strong {
  font-size: .76rem;
}

.team-rep-transfers-page .transfer-context-footer {
  min-height: 42px;
  padding-top: 12px;
}

.team-rep-transfers-page .transfer-context-footer p {
  font-size: .7rem;
}

.team-rep-transfers-page .transfer-journal-card {
  gap: 0;
  padding: 0;
  overflow: hidden;
  border-color: rgba(124, 163, 255, .17);
  border-radius: 12px;
  background: rgba(9, 16, 36, .78);
}

.team-rep-transfers-page .transfer-journal-heading {
  padding: 17px 20px 10px;
}

.transfer-journal-meta {
  display: flex;
  gap: 16px;
  padding: 0 20px 16px;
  color: var(--muted);
  font-size: .68rem;
}

.transfer-journal-meta b {
  color: var(--text);
  font-variant-numeric: tabular-nums;
}

.team-rep-transfers-page .transfer-journal-columns,
.team-rep-transfers-page .transfer-journal-row {
  grid-template-columns: minmax(180px, 1.15fr) minmax(230px, 1.35fr) minmax(120px, .7fr) minmax(145px, .82fr) minmax(205px, auto);
  gap: 16px;
}

.team-rep-transfers-page .transfer-journal-columns {
  padding: 10px 20px;
  border-top: 1px solid rgba(124, 163, 255, .12);
  border-bottom: 1px solid rgba(124, 163, 255, .12);
  background: rgba(124, 163, 255, .035);
  font-size: .62rem;
}

.team-rep-transfers-page .transfer-journal-list {
  gap: 0;
}

.team-rep-transfers-page .transfer-journal-row {
  min-height: 68px;
  padding: 12px 20px;
  border: 0;
  border-bottom: 1px solid rgba(124, 163, 255, .1);
  border-radius: 0;
  background: transparent;
}

.team-rep-transfers-page .transfer-journal-row:last-child {
  border-bottom: 0;
}

.team-rep-transfers-page .transfer-player-cell strong,
.team-rep-transfers-page .transfer-route-cell > span,
.team-rep-transfers-page .transfer-route-cell > strong,
.team-rep-transfers-page .transfer-date-cell strong {
  font-size: .74rem;
}

.team-rep-transfers-page .transfer-player-cell > span,
.team-rep-transfers-page .transfer-date-cell > span {
  font-size: .65rem;
}

.team-rep-transfers-page .transfer-decision {
  min-height: 34px;
  border-radius: 7px;
  font-size: .65rem;
}

.team-rep-transfers-page .pagination-bar {
  margin: 0;
  padding: 14px 20px;
  border-top: 1px solid rgba(124, 163, 255, .12);
}

.transfer-create-modal {
  width: min(760px, calc(100vw - 32px));
  max-width: 760px;
  padding: 22px;
}

.transfer-create-flow {
  gap: 16px 18px;
}

.transfer-create-step {
  gap: 8px;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: transparent;
}

.transfer-create-step-label strong {
  font-size: .74rem;
}

.transfer-create-step-label small {
  font-size: .65rem;
}

.transfer-create-summary {
  margin-top: 18px;
  padding: 14px 0 0;
  border: 0;
  border-top: 1px solid rgba(124, 163, 255, .14);
  border-radius: 0;
  background: transparent;
}

.transfer-create-summary.is-ready {
  border-color: rgba(97, 232, 162, .3);
  background: transparent;
}

@media (max-width: 1080px) {
  .team-rep-transfers-page .transfer-journal-row {
    padding: 15px 20px;
  }
}

@media (max-width: 760px) {
  .team-rep-transfers-page .transfer-page-header {
    padding: 18px 14px;
  }

  .team-rep-transfers-page .transfer-context-card {
    padding: 14px;
  }

  .team-rep-transfers-page .transfer-context-metrics {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .team-rep-transfers-page .transfer-context-metrics > div {
    border-right: 1px solid rgba(124, 163, 255, .12);
    border-bottom: 0;
  }

  .team-rep-transfers-page .transfer-context-metrics > div:last-child {
    border-right: 0;
  }

  .team-rep-transfers-page .transfer-journal-heading,
  .transfer-journal-meta {
    padding-left: 14px;
    padding-right: 14px;
  }
}

@media (max-width: 560px) {
  .team-rep-transfers-page .transfer-context-metrics {
    grid-template-columns: 1fr;
  }

  .team-rep-transfers-page .transfer-context-metrics > div {
    border-right: 0;
    border-bottom: 1px solid rgba(124, 163, 255, .12);
  }

  .transfer-journal-meta {
    flex-wrap: wrap;
    gap: 6px 14px;
  }

  .team-rep-transfers-page .transfer-journal-row {
    padding: 14px;
  }
}
</style>

<style scoped>
.team-rep-transfers-page{max-width:1280px;margin-inline:auto;display:grid;gap:20px}.team-rep-transfers-page .transfer-control-card{border-radius:16px}.team-rep-transfers-page .transfer-page-header{padding:24px 28px}.team-rep-transfers-page .transfer-page-header .section-title{font-size:1.65rem}.team-rep-transfers-page .transfer-page-header .muted-text{font-size:.9rem;margin-top:8px}.team-rep-transfers-page .transfer-context-card{padding:22px 28px}.team-rep-transfers-page .transfer-context-layout{display:grid;grid-template-columns:minmax(230px,1fr) minmax(210px,.7fr) auto;align-items:center;gap:24px}.team-rep-transfers-page .transfer-season-field>span{font-size:.7rem;color:var(--brand);text-transform:uppercase;letter-spacing:.06em}.team-rep-transfers-page .transfer-season-field select{font-size:.9rem;min-height:44px}.transfer-window-state{display:flex;align-items:center;gap:12px;padding:14px 18px;border:1px solid rgba(255,99,113,.2);border-radius:10px;background:rgba(255,99,113,.05)}.transfer-window-state>div{display:grid;gap:5px}.transfer-window-state strong{font-size:.95rem;color:#ff8792}.transfer-window-state span{font-size:.8rem;color:var(--muted)}.transfer-window-state .transfer-window-dot{width:8px;height:8px;flex-shrink:0;border-radius:50%;background:#ff8792}.transfer-window-state.is-open{border-color:rgba(97,232,162,.25);background:rgba(97,232,162,.06)}.transfer-window-state.is-open strong{color:var(--brand)}.transfer-window-state.is-open .transfer-window-dot{background:var(--brand)}.transfer-window-note{font-size:.8rem;color:var(--muted);margin:16px 0 0}.team-rep-transfers-page .transfer-journal-heading{padding:22px 28px}.team-rep-transfers-page .transfer-step-heading h3{font-size:1.2rem}.team-rep-transfers-page .transfer-journal-columns{grid-template-columns:minmax(0,1fr) 210px 230px;padding:12px 28px;font-size:.7rem}.team-rep-transfers-page .transfer-journal-list{padding:0}.team-rep-transfers-page .transfer-journal-row{display:grid;grid-template-columns:minmax(0,1fr) 210px 230px;gap:12px 24px;padding:22px 28px;background:transparent;align-items:center}.transfer-player-cell{grid-column:1;grid-row:1}.transfer-route-cell{grid-column:1;grid-row:2}.transfer-status-cell{grid-column:2;grid-row:1/3}.transfer-row-actions{grid-column:3;grid-row:1/3;justify-content:flex-end}.transfer-player-cell>small,.transfer-route-cell>small,.transfer-status-cell>small,.transfer-row-actions>small{display:none}.team-rep-transfers-page .transfer-player-cell strong{font-size:1.05rem;line-height:1.4}.team-rep-transfers-page .transfer-route-cell{display:flex;gap:12px;flex-wrap:wrap}.team-rep-transfers-page .transfer-route-cell>span,.team-rep-transfers-page .transfer-route-cell>strong{font-size:.95rem;white-space:normal;overflow:visible}.team-rep-transfers-page .transfer-status-cell .team-rep-season-chip{font-size:.8rem;padding:7px 11px;white-space:normal}.team-rep-transfers-page .transfer-decision{font-size:.82rem;padding:9px 13px}.transfer-request-details{grid-column:1/-1;border-top:1px solid var(--line);padding-top:12px}.transfer-request-details summary{color:var(--muted);font-size:.8rem;cursor:pointer;width:fit-content}.transfer-request-details summary:hover{color:var(--brand)}.transfer-request-details dl{display:grid;gap:14px;margin:16px 0 0;padding:16px;background:rgba(124,163,255,.04);border-radius:8px}.transfer-request-details dl>div{display:grid;gap:6px}.transfer-request-details dt{color:var(--muted);font-size:.75rem}.transfer-request-details dd{margin:0;font-size:.9rem;line-height:1.5;overflow-wrap:anywhere}.transfer-create-modal .transfer-create-step-label small{display:none}.transfer-create-modal .transfer-create-step-label strong{font-size:.9rem}.transfer-create-modal .transfer-create-step{gap:10px}.transfer-create-modal .transfer-create-header .section-title{font-size:1.3rem}
.team-rep-transfers-page .transfer-journal.is-readonly .transfer-journal-columns,.team-rep-transfers-page .transfer-journal.is-readonly .transfer-journal-row{grid-template-columns:minmax(0,1fr) 240px}.transfer-journal.is-readonly .transfer-row-actions{display:none}
@media(max-width:1000px){.team-rep-transfers-page .transfer-journal-columns{grid-template-columns:minmax(0,1fr) 190px 180px}.team-rep-transfers-page .transfer-journal-row{grid-template-columns:minmax(0,1fr) 190px 180px}.team-rep-transfers-page .transfer-context-layout{grid-template-columns:1fr 1fr}.transfer-context-layout>.btn-primary{grid-column:1/-1;justify-self:start}}
@media(max-width:640px){.team-rep-transfers-page .transfer-journal.is-readonly .transfer-journal-row{grid-template-columns:1fr}.team-rep-transfers-page .transfer-page-header,.team-rep-transfers-page .transfer-context-card,.team-rep-transfers-page .transfer-journal-heading{padding:20px}.team-rep-transfers-page .transfer-context-layout{grid-template-columns:1fr;gap:16px}.transfer-context-layout>.btn-primary{width:100%}.team-rep-transfers-page .transfer-journal-columns{display:none}.team-rep-transfers-page .transfer-journal-row{grid-template-columns:1fr;gap:14px;padding:20px}.transfer-player-cell,.transfer-route-cell,.transfer-status-cell,.transfer-row-actions{grid-column:1;grid-row:auto}.transfer-row-actions{justify-content:flex-start}.transfer-request-details{grid-column:1}.team-rep-transfers-page .transfer-player-cell strong{font-size:1rem}}
</style>

<style scoped>
/* Controls occupy a common row; the season label has its own grid row. */
.team-rep-transfers-page .transfer-context-layout{align-items:end;grid-template-columns:minmax(230px,1fr) minmax(230px,.7fr) auto;gap:24px}
.team-rep-transfers-page .transfer-season-field{display:grid;gap:10px;margin:0}
.team-rep-transfers-page .transfer-season-field select{height:56px;min-height:56px;margin:0}
.team-rep-transfers-page .transfer-window-state{height:56px;min-height:56px;box-sizing:border-box;padding:8px 16px}
.team-rep-transfers-page .transfer-window-state>div{gap:4px}
.team-rep-transfers-page .transfer-context-layout>.btn-primary{grid-column:auto;justify-self:end;align-self:end;width:auto;height:56px;min-height:56px;margin:0;padding:0 20px;white-space:nowrap}
@media(max-width:900px){.team-rep-transfers-page .transfer-context-layout{grid-template-columns:minmax(0,1fr) minmax(0,1fr);gap:16px}.team-rep-transfers-page .transfer-context-layout>.btn-primary{grid-column:1/-1;justify-self:start}}
@media(max-width:640px){.team-rep-transfers-page .transfer-context-layout{grid-template-columns:1fr}.team-rep-transfers-page .transfer-context-layout>.btn-primary{grid-column:1;width:100%;justify-self:stretch}}
</style>
