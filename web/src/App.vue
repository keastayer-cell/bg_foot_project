<template>
  <div class="app-shell">
    <LeagueHeader
      :open-login="() => openAuthModal('login')"
      :open-profile="openProfile"
      :logout="handleLogout"
      :user="user"
      :authenticated="isAuthenticated"
      :team-label="isTeamRep ? teamRepLabel : ''"
      :show-admin="canSeeAdmin()"
      :show-api="canSeeApiExplorer()"
    />

    <main id="league-content" tabindex="-1" class="content-wrap">
      <router-view />
    </main>

    <footer class="global-footer-contact">
      <p class="global-footer-contact-kicker">Связаться с администрацией:</p>
      <div class="global-footer-contact-grid">
        <div class="global-footer-contact-item">
          <span class="global-footer-contact-label">Почта</span>
          <a class="global-footer-contact-link" href="mailto:info@bgfoot.ru">info@bgfoot.ru</a>
        </div>
        <div class="global-footer-contact-item">
          <span class="global-footer-contact-label">Телеграм</span>
          <a class="global-footer-contact-link" href="https://t.me/tvoybatya8" target="_blank" rel="noopener noreferrer">Написать TG</a>
        </div>
      </div>
    </footer>

    <div v-if="authModalOpen" class="modal-backdrop" @click.self="closeAuthModal">
      <article ref="authDialogElement" class="card auth-modal auth-dialog" role="dialog" aria-modal="true" :aria-label="authMode === 'forgot' ? 'Восстановление доступа' : 'Авторизация'" @keydown="handleDialogKeys">
        <div class="toolbar auth-modal-head">
          <div v-if="desktop" class="auth-brand">
            <img :src="emblem" alt="" width="34" height="34" />
            Футбол Богородск
          </div>
          <div v-else class="auth-modal-title-block">
            <span class="auth-modal-kicker">Личный кабинет</span>
            <h3 class="section-title">{{ authMode === 'forgot' ? 'Восстановление доступа' : 'Авторизация' }}</h3>
          </div>
          <button class="btn-ghost auth-modal-close" type="button" aria-label="Закрыть" @click="closeAuthModal">
            <svg v-if="desktop" viewBox="0 0 24 24" aria-hidden="true"><path d="M5 5l14 14M5 19 19 5"/></svg>
            <template v-else>Закрыть</template>
          </button>
        </div>

        <div v-if="authMode !== 'forgot'" class="auth-tabs-shell">
          <div class="auth-tabs" role="tablist" aria-label="Режим авторизации">
            <button
              class="btn-ghost auth-tab-btn"
              :class="{ 'auth-tab-active': authMode === 'login' }"
              type="button"
              role="tab"
              :aria-selected="authMode === 'login'"
              @click="authMode = 'login'"
            >
              Вход
            </button>
            <button
              class="btn-ghost auth-tab-btn"
              :class="{ 'auth-tab-active': authMode === 'register' }"
              type="button"
              role="tab"
              :aria-selected="authMode === 'register'"
              @click="authMode = 'register'"
            >
              Регистрация
            </button>
          </div>
        </div>

        <form v-if="authMode !== 'forgot'" class="auth-form" @submit.prevent="submitAuth">
          <label class="auth-field">
            <span class="auth-field-label">Email</span>
            <input v-model.trim="authForm.email" type="email" autocomplete="email" required />
          </label>

          <label v-if="authMode === 'register'" class="auth-field">
            <span class="auth-field-label">Имя</span>
            <input v-model.trim="authForm.name" type="text" minlength="2" maxlength="120" autocomplete="name" required />
          </label>

          <div class="auth-field auth-password-field">
            <label for="account-password" class="auth-field-label">Пароль</label>
            <div class="password-input-wrap">
              <input
                id="account-password"
                v-model="authForm.password"
                :type="showPassword ? 'text' : 'password'"
                minlength="6"
                maxlength="120"
                :autocomplete="authMode === 'register' ? 'new-password' : 'current-password'"
                required
              />
              <button
                class="btn-ghost password-toggle"
                type="button"
                :aria-label="showPassword ? 'Скрыть пароль' : 'Показать пароль'"
                @click="showPassword = !showPassword"
              >
                <svg v-if="desktop" viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z"/>
                  <circle cx="12" cy="12" r="3"/>
                  <path v-if="showPassword" d="M3 3l18 18"/>
                </svg>
                <template v-else>{{ showPassword ? '🙈' : '👁' }}</template>
              </button>
            </div>
            <button v-if="desktop && authMode === 'login'" type="button" class="auth-forgot-link"
              @click="openForgotPassword">Забыли пароль?</button>
          </div>

          <button
            v-if="!desktop && authMode === 'login'"
            class="auth-forgot-link"
            type="button"
            @click="openForgotPassword"
          >
            Забыли пароль?
          </button>

          <p class="error-text" v-if="authError">{{ authError }}</p>
          <p class="success-text" v-if="authOk">{{ authOk }}</p>

          <div class="actions-row auth-actions-row">
            <p v-if="!desktop || authMode === 'register'" class="auth-actions-note">
              {{ authMode === 'register' ? 'После регистрации вход выполнится автоматически.' : 'Данные сохраняются в защищенной сессии.' }}
            </p>
            <button class="btn-primary auth-submit-btn" type="submit" :disabled="authSubmitting">
              {{ authSubmitting ? 'Подождите...' : authMode === 'register' ? 'Зарегистрироваться' : 'Войти' }}
            </button>
          </div>
        </form>

        <form v-else class="auth-form" @submit.prevent="submitForgotPassword">
          <h2 v-if="desktop" class="auth-recovery-title">Восстановление доступа</h2>
          <p class="auth-forgot-description">
            Укажите email аккаунта. Если он зарегистрирован, мы отправим ссылку для создания нового пароля.
          </p>

          <label class="auth-field">
            <span class="auth-field-label">Email</span>
            <input v-model.trim="forgotPasswordEmail" type="email" autocomplete="email" required />
          </label>

          <p class="error-text" v-if="authError">{{ authError }}</p>
          <p class="success-text" v-if="authOk">{{ authOk }}</p>

          <div class="actions-row auth-actions-row">
            <button class="btn-ghost" type="button" :disabled="authSubmitting" @click="returnToLogin">
              Вернуться ко входу
            </button>
            <button class="btn-primary auth-submit-btn" type="submit" :disabled="authSubmitting || Boolean(authOk)">
              {{ authSubmitting ? 'Подождите...' : 'Сбросить пароль' }}
            </button>
          </div>
        </form>
      </article>
    </div>

    <div v-if="passwordChangeModalOpen" class="modal-backdrop password-change-backdrop">
      <article class="card auth-modal password-change-modal">
        <div class="toolbar auth-modal-head">
          <h3 class="section-title">Смена пароля обязательна</h3>
          <button v-if="!passwordChangeSubmitting" class="btn-ghost" type="button" @click="handleLogout">Выйти</button>
        </div>

        <form class="auth-form" @submit.prevent="submitPasswordChange">
          <p class="muted-text">
            Администратор сбросил ваш пароль на временный. Для продолжения работы задайте новый личный пароль.
          </p>

          <label>
            Текущий временный пароль
            <input v-model="passwordChangeForm.currentPassword" type="password" minlength="6" maxlength="120" required />
          </label>

          <label>
            Новый пароль
            <input v-model="passwordChangeForm.newPassword" type="password" minlength="6" maxlength="120" required />
          </label>

          <label>
            Повторите новый пароль
            <input v-model="passwordChangeForm.confirmPassword" type="password" minlength="6" maxlength="120" required />
          </label>

          <p class="error-text" v-if="passwordChangeError">{{ passwordChangeError }}</p>
          <p class="success-text" v-if="passwordChangeOk">{{ passwordChangeOk }}</p>

          <div class="actions-row">
            <button class="btn-primary" type="submit" :disabled="passwordChangeSubmitting">
              {{ passwordChangeSubmitting ? 'Подождите...' : 'Сменить пароль' }}
            </button>
          </div>
        </form>
      </article>
    </div>

    <ConfirmDialog />
  </div>
</template>

<script setup>
import { computed, inject, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import ConfirmDialog from './components/ConfirmDialog.vue'
import emblem from './assets/league-emblem.png'
import LeagueHeader from './tribune/LeagueHeader.vue'
import { useAuth } from './store/auth'
import { requestPasswordReset } from './api/auth'

const desktop = inject('tribuneDesktop', false)
const authDialogElement = ref(null)
let dialogReturnFocus = null

const { user, isAuthenticated, register, login, logout, changePassword, ensureSession, hasRole } = useAuth()
const router = useRouter()
const apiBaseUrl = import.meta.env.VITE_API_BASE_URL || 'http://127.0.0.1:8080'

const authModalOpen = ref(false)

watch(authModalOpen, async (open) => {
  if (open) {
    dialogReturnFocus = document.activeElement
    await nextTick()
    authDialogElement.value?.querySelector(desktop.value ? 'input:not([disabled])' : 'input:not([disabled]), button:not([disabled])')?.focus()
  } else {
    dialogReturnFocus?.focus()
  }
})

function handleDialogKeys(event) {
  if (event.key === 'Escape') { event.preventDefault(); closeAuthModal(); return }
  if (event.key !== 'Tab') return
  const controls = [...authDialogElement.value.querySelectorAll('a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), [tabindex="0"]')].filter((element) => element.getClientRects().length)
  const first = controls[0]
  const last = controls[controls.length - 1]
  if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus() }
  if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus() }
}
const authMode = ref('login')
const authSubmitting = ref(false)
const authError = ref('')
const authOk = ref('')
const showPassword = ref(false)
const forgotPasswordEmail = ref('')
const passwordChangeModalOpen = ref(false)
const passwordChangeSubmitting = ref(false)
const passwordChangeError = ref('')
const passwordChangeOk = ref('')

const authForm = reactive({
  email: '',
  name: '',
  password: '',
})

const passwordChangeForm = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const isTeamRep = computed(() => (
  isAuthenticated.value
  && hasRole('TEAM_REP')
  && Number(user.value?.teamId) > 0
))
const teamRepLabel = computed(() => {
  const teamName = String(user.value?.teamName || '').trim()
  return `Команда: ${teamName}`
})

watch(authMode, async mode => {
  resetMessages()
  showPassword.value = false
  if (desktop.value && authModalOpen.value) {
    await nextTick()
    authDialogElement.value?.querySelector(mode === 'register' ? 'input[autocomplete=name]' : 'input[type=email]')?.focus()
  }
})

function resetMessages() {
  authError.value = ''
  authOk.value = ''
}

function openAuthModal(mode) {
  authMode.value = mode
  resetMessages()
  authModalOpen.value = true
}

function closeAuthModal() {
  authModalOpen.value = false
  authSubmitting.value = false
  showPassword.value = false
  resetMessages()
}

function openForgotPassword() {
  forgotPasswordEmail.value = authForm.email
  authMode.value = 'forgot'
  resetMessages()
}

function returnToLogin() {
  authMode.value = 'login'
  resetMessages()
}

async function submitForgotPassword() {
  authSubmitting.value = true
  resetMessages()

  try {
    await requestPasswordReset(apiBaseUrl, forgotPasswordEmail.value)
    authOk.value = 'Если аккаунт с такой почтой существует, ссылка для сброса пароля отправлена.'
  } catch (error) {
    authError.value = error.message || 'Не удалось запросить сброс пароля.'
  } finally {
    authSubmitting.value = false
  }
}

function resetPasswordChangeMessages() {
  passwordChangeError.value = ''
  passwordChangeOk.value = ''
}

function syncPasswordChangeModal() {
  const required = Boolean(isAuthenticated.value && user.value?.mustChangePassword)
  passwordChangeModalOpen.value = required
  if (!required) {
    passwordChangeSubmitting.value = false
    passwordChangeForm.currentPassword = ''
    passwordChangeForm.newPassword = ''
    passwordChangeForm.confirmPassword = ''
    resetPasswordChangeMessages()
  }
}

async function submitAuth() {
  authSubmitting.value = true
  resetMessages()

  try {
    if (authMode.value === 'register') {
      await register(authForm)
      authOk.value = 'Регистрация успешна. Вы вошли в систему.'
    } else {
      await login(authForm)
      authOk.value = user.value?.mustChangePassword
        ? 'Вход выполнен. Требуется сменить временный пароль.'
        : 'Вход выполнен.'
    }

    authForm.password = ''
    setTimeout(() => {
      closeAuthModal()
      syncPasswordChangeModal()
    }, 300)
  } catch (error) {
    authError.value = error.message || 'Не удалось выполнить запрос.'
  } finally {
    authSubmitting.value = false
  }
}

async function submitPasswordChange() {
  resetPasswordChangeMessages()

  if (passwordChangeForm.newPassword !== passwordChangeForm.confirmPassword) {
    passwordChangeError.value = 'Новый пароль и его повтор должны совпадать.'
    return
  }

  passwordChangeSubmitting.value = true
  try {
    await changePassword({
      currentPassword: passwordChangeForm.currentPassword,
      newPassword: passwordChangeForm.newPassword,
    })
    passwordChangeOk.value = 'Пароль успешно обновлен.'
    passwordChangeForm.currentPassword = ''
    passwordChangeForm.newPassword = ''
    passwordChangeForm.confirmPassword = ''
    syncPasswordChangeModal()
  } catch (error) {
    passwordChangeError.value = error.message || 'Не удалось сменить пароль.'
  } finally {
    passwordChangeSubmitting.value = false
  }
}

async function handleLogout() {
  await logout({ remote: true, suppressErrors: true })
  router.replace('/')
}

function openProfile() {
  router.push('/profile')
}

function canSeeAdmin() {
  return isAuthenticated.value && (hasRole('SUPER_ADMIN') || hasRole('REFEREE'))
}

function canSeeApiExplorer() {
  return isAuthenticated.value && hasRole('SUPER_ADMIN')
}

onMounted(async () => {
  try {
    if (!isAuthenticated.value) {
      await ensureSession()
    }
    syncPasswordChangeModal()
  } catch (error) {
    authError.value = error.message || 'Не удалось обновить сессию.'
  }
})

watch(
  () => user.value?.mustChangePassword,
  () => {
    syncPasswordChangeModal()
  }
)
</script>
