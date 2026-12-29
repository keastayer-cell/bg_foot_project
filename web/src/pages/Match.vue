<template>
  <section class="section-wrap">
    <article class="card" v-if="loading">
      <p class="muted-text">Загрузка матча...</p>
    </article>

    <article class="card" v-else-if="pageError">
      <h2 class="section-title">Матч недоступен</h2>
      <p class="error-text">{{ pageError }}</p>
      <router-link class="btn-ghost" :to="backLinkTarget">{{ backLinkLabel }}</router-link>
    </article>

    <article class="card match-screen" :class="{ 'protocol-editing': showProtocolEditor }" v-else-if="match">
      <div class="match-topbar">
        <div class="match-topbar-actions">
          <router-link class="btn-ghost match-back-link" :to="backLinkTarget"><UiIcon name="arrow-left" :size="14" /><span>{{ backLinkArrowLabel }}</span></router-link>
          <button v-if="canDownloadProtocol" class="btn-ghost" type="button" @click="downloadProtocolPdf" :disabled="downloadingProtocolPdf">
            {{ downloadingProtocolPdf ? 'Подготовка PDF...' : 'Скачать протокол PDF' }}
          </button>
        </div>
        <div class="match-statuses">
          <span class="match-status-badge">{{ scheduleStatusLabel(match.scheduleStatus) }}</span>
          <span
            v-if="!$slots.scoreboard || scheduleStatusLabel(match.scheduleStatus) !== matchStatusLabel(match.protocol?.status)"
            class="match-status-badge"
          >{{ matchStatusLabel(match.protocol?.status) }}</span>
        </div>
      </div>

      <p v-if="protocolDownloadError" class="error-text">{{ protocolDownloadError }}</p>

      <slot name="scoreboard" :match="match" :result="protocolResultLabel(match.protocol)"
        :saved-stats="savedStatsFor" :player-name="lineupPlayerDisplayName">
        <div class="match-hero" @contextmenu="vkMenu?.openContext($event)">
          <div class="match-vk-actions">
            <VkShareMenu
              ref="vkMenu"
              type="match"
              :data="{ match }"
              :filename="match.homeTeam.name + '-' + match.awayTeam.name + '-' + (match.tourName || '')"
              label="Матч"
            />
          </div>
          <div class="match-team-card">
            <img v-if="match.homeTeam.logoDataUrl" :src="match.homeTeam.logoDataUrl" :alt="match.homeTeam.name" class="match-team-logo" />
            <h2>{{ match.homeTeam.name }}</h2>
          </div>

          <div class="match-score-card">
            <p class="match-date">{{ formatDateTime(match.kickoffAt) }}</p>
            <p v-if="match.venue" class="muted-text">{{ match.venue.name }}<template v-if="match.venue.address"> · {{ match.venue.address }}</template></p>
            <p v-if="match.scheduleStatus === 'RESCHEDULED' && match.originalKickoffAt" class="match-schedule-note">Перенесён с {{ formatDateTime(match.originalKickoffAt) }}</p>
            <p v-if="match.scheduleChangeReason" class="match-schedule-note">Причина: {{ match.scheduleChangeReason }}</p>
            <div class="match-score">{{ matchScoreLabel(match.protocol) }}</div>
            <p v-if="protocolResultLabel(match.protocol)" class="match-result-note">{{ protocolResultLabel(match.protocol) }}</p>
            <p class="muted-text">{{ match.seasonName }} · {{ match.tourName }}</p>
          </div>

          <div class="match-team-card">
            <img v-if="match.awayTeam.logoDataUrl" :src="match.awayTeam.logoDataUrl" :alt="match.awayTeam.name" class="match-team-logo" />
            <h2>{{ match.awayTeam.name }}</h2>
          </div>
        </div>
      </slot>
      <MatchDraftBanner
        v-if="showProtocolEditor && pendingProtocolDraft"
        class="protocol-draft-banner"
        :draft="pendingProtocolDraft"
        title="Есть несохранённый черновик протокола"
        :disabled="protocolSaving"
        @restore="restoreProtocolDraft"
        @discard="discardProtocolDraft"
      />

      <section class="lineup-grid">
        <article class="match-section lineup-card" :class="{ 'editing-stats': showProtocolEditor }" v-for="lineup in lineupCards" :key="lineup.teamId">
          <div class="section-head match-section-head">
            <div>
              <slot name="lineup-title" :lineup="lineup" :match="match">
                <h3 class="section-title">Состав: {{ lineup.teamName }}</h3>
              </slot>
            </div>
            <span class="muted-text">{{ lineupSubmittedLabel(lineup) }}</span>
          </div>

          <div v-if="(showProtocolEditor || isVerifiedProtocol) && lineup.players?.length" class="lineup-stats-head" aria-hidden="true">
            <span class="lineup-stats-player-label">Игрок</span>
            <template v-if="showProtocolEditor">
              <span v-for="field in scoringFields" :key="field.key" class="lineup-stat-heading" :title="field.label">{{ field.short }}</span>
            </template>
            <span v-else class="lineup-stat-heading goals-heading" title="Голы"><UiIcon name="ball" :size="14" /></span>
            <span class="lineup-stat-heading yellow-heading" title="Желтые карточки"><span class="heading-card"></span></span>
            <span class="lineup-stat-heading red-heading" title="Красные карточки"><span class="heading-card"></span></span>
          </div>

          <div v-if="lineup.players?.length" class="lineup-groups">
            <section v-for="group in lineupPlayerGroups(lineup)" :key="`${lineup.teamId}-${group.key}`" class="lineup-group">
              <div class="lineup-group-head">
                <strong>{{ group.title }}</strong>
                <span>{{ group.countLabel }}</span>
              </div>
              <ol class="lineup-list">
            <li class="lineup-item" :class="{ 'lineup-item-with-stats': showProtocolEditor || isVerifiedProtocol }" v-for="player in group.players" :key="player.playerId">
              <div class="lineup-player-main">
                <span class="lineup-order">{{ player.sortOrder }}</span>
                <div class="lineup-player-inline">
                  <slot name="player" :player="player" :display-name="lineupPlayerDisplayName(lineup, player)">
                    <span class="player-name-single-line">{{ lineupPlayerDisplayName(lineup, player) }}</span>
                  </slot>
                  <template v-if="isVerifiedProtocol && !showProtocolEditor">
                    <template v-for="field in scoringFields.slice(1)" :key="field.key">
                      <strong v-if="savedStatsFor(lineup.teamId, player.playerId)[field.key]" :title="field.label">
                        {{ field.short }}×{{ savedStatsFor(lineup.teamId, player.playerId)[field.key] }}
                      </strong>
                    </template>
                  </template>
                  <span v-if="player.isGoalkeeper" class="goalkeeper-badge" aria-label="Вратарь" title="Вратарь">ВР</span>
                  <span v-if="player.suspended" class="player-suspension-badge" :title="player.suspensionReason || 'Игрок дисквалифицирован'">Дискв.</span>
                </div>
              </div>

              <template v-if="showProtocolEditor && isMobile">
                <div class="mobile-protocol-stats">
                  <div v-for="field in mobileStatFields" :key="field.key" class="mobile-protocol-stat">
                    <span class="mobile-protocol-stat-label">{{ field.label }}</span>
                    <div
                      v-if="field.key === 'redCards' && Number(findOrCreateDraftPlayerStat(lineup, player).yellowCards) === 2 && !Number(findOrCreateDraftPlayerStat(lineup, player).redCards)"
                      class="mobile-second-yellow"
                      role="img"
                      aria-label="Удаление за вторую ЖК"
                    >
                      <span class="lineup-stat-marker card-marker red-card-marker" />
                      <span>Удаление за вторую ЖК</span>
                    </div>
                    <div v-else class="mobile-stepper">
                      <button
                        type="button"
                        :aria-label="'Уменьшить: ' + field.label + ', ' + lineupPlayerDisplayName(lineup, player)"
                        :disabled="protocolStatsDisabled || Number(findOrCreateDraftPlayerStat(lineup, player)[field.key] || 0) <= 0"
                        @click="stepStat(lineup, player, field.key, -1)"
                      ><svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true"><path d="M3 8h10" /></svg></button>
                      <input
                        v-model.number="findOrCreateDraftPlayerStat(lineup, player)[field.key]"
                        :disabled="protocolStatsDisabled"
                        :max="Number.isFinite(statMax(findOrCreateDraftPlayerStat(lineup, player), field.key)) ? statMax(findOrCreateDraftPlayerStat(lineup, player), field.key) : undefined"
                        min="0"
                        type="number"
                        inputmode="numeric"
                        class="lineup-stat-input"
                        :aria-label="field.label"
                      />
                      <button
                        type="button"
                        :aria-label="'Увеличить: ' + field.label + ', ' + lineupPlayerDisplayName(lineup, player)"
                        :disabled="protocolStatsDisabled || Number(findOrCreateDraftPlayerStat(lineup, player)[field.key] || 0) >= statMax(findOrCreateDraftPlayerStat(lineup, player), field.key)"
                        @click="stepStat(lineup, player, field.key, 1)"
                      ><svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true"><path d="M3 8h10M8 3v10" /></svg></button>
                    </div>
                  </div>
                </div>
              </template>

              <template v-else-if="showProtocolEditor">
                <label v-for="field in scoringFields" :key="field.key" class="lineup-stat-cell goals-stat-cell" :title="field.label">
                  <input
                    v-model.number="findOrCreateDraftPlayerStat(lineup, player)[field.key]"
                    :disabled="protocolSaving || technicalOnly || isTechnicalDefeatDraft"
                    min="0"
                    type="number"
                    class="lineup-stat-input"
                    :aria-label="field.label"
                  />
                </label>
                <label class="lineup-stat-cell yellow-stat-cell" title="Желтые карточки">
                  <input
                    v-model.number="findOrCreateDraftPlayerStat(lineup, player).yellowCards"
                    :max="findOrCreateDraftPlayerStat(lineup, player).redCards ? 1 : 2"
                    :disabled="protocolSaving || technicalOnly || isTechnicalDefeatDraft"
                    min="0"
                    type="number"
                    class="lineup-stat-input"
                    aria-label="Желтые карточки"
                  />
                </label>
                <span
                  v-if="findOrCreateDraftPlayerStat(lineup, player).yellowCards === 2 && !findOrCreateDraftPlayerStat(lineup, player).redCards"
                  class="lineup-stat-cell red-stat-cell"
                  title="Удаление за вторую ЖК"
                >
                  <span class="lineup-stat-marker card-marker red-card-marker" role="img" aria-label="Удаление за вторую ЖК" />
                </span>
                <label v-else class="lineup-stat-cell red-stat-cell" title="Прямая красная карточка">
                  <input
                    v-model.number="findOrCreateDraftPlayerStat(lineup, player).redCards"
                    max="1"
                    :disabled="protocolSaving || technicalOnly || isTechnicalDefeatDraft"
                    min="0"
                    type="number"
                    class="lineup-stat-input"
                    aria-label="Красные карточки"
                  />
                </label>
              </template>

              <template v-else-if="isVerifiedProtocol">
                <span class="lineup-stat-cell goals-stat-cell">
                  <span
                    v-if="savedStatsFor(lineup.teamId, player.playerId).goals"
                    class="lineup-stat-marker goal-marker"
                    :title="`Голы: ${savedStatsFor(lineup.teamId, player.playerId).goals}`"
                    :aria-label="`Голы: ${savedStatsFor(lineup.teamId, player.playerId).goals}`"
                  >
                    <span class="soccer-ball"><UiIcon name="ball" :size="15" /></span>
                    <span v-if="savedStatsFor(lineup.teamId, player.playerId).goals > 1" class="stat-count-badge">{{ savedStatsFor(lineup.teamId, player.playerId).goals }}</span>
                  </span>
                </span>
                <span class="lineup-stat-cell yellow-stat-cell">
                  <span
                    v-if="savedStatsFor(lineup.teamId, player.playerId).yellowCards"
                    class="lineup-stat-marker card-marker yellow-card-marker"
                    :title="`Желтые карточки: ${savedStatsFor(lineup.teamId, player.playerId).yellowCards}`"
                    :aria-label="`Желтые карточки: ${savedStatsFor(lineup.teamId, player.playerId).yellowCards}`"
                  >
                    <span v-if="savedStatsFor(lineup.teamId, player.playerId).yellowCards > 1" class="stat-count-badge">{{ savedStatsFor(lineup.teamId, player.playerId).yellowCards }}</span>
                  </span>
                </span>
                <span class="lineup-stat-cell red-stat-cell">
                  <span
                    v-if="savedStatsFor(lineup.teamId, player.playerId).redCards"
                    class="lineup-stat-marker card-marker red-card-marker"
                    role="img"
                    :title="dismissalLabel(savedStatsFor(lineup.teamId, player.playerId))"
                    :aria-label="dismissalLabel(savedStatsFor(lineup.teamId, player.playerId))"
                  >
                    <span v-if="savedStatsFor(lineup.teamId, player.playerId).redCards > 1" class="stat-count-badge">{{ savedStatsFor(lineup.teamId, player.playerId).redCards }}</span>
                  </span>
                </span>
              </template>

            </li>
              </ol>
            </section>
          </div>
          <p class="empty-text" v-else>Заявка этой команды пока не подана.</p>

          <MatchDraftBanner
            v-if="canEditLineup(lineup.teamId) && pendingRosterDrafts[String(lineup.teamId)] && !activeLineupForModal"
            :draft="pendingRosterDrafts[String(lineup.teamId)]"
            :title="'Есть несохранённый черновик состава: ' + lineup.teamName"
            :disabled="Boolean(lineupSaving[lineup.teamId])"
            @restore="restoreSavedRoster(lineup.teamId)"
            @discard="discardRosterDraft(lineup.teamId)"
          />

          <div v-if="canEditLineup(lineup.teamId)" class="lineup-editor">
            <div class="lineup-editor-head">
              <strong>Редактирование заявки</strong>
              <span class="muted-text">В заявке: {{ lineup.players?.length || 0 }}</span>
            </div>

            <p class="muted-text" v-if="lineup.availablePlayers?.length">Доступно к добавлению: {{ lineup.availablePlayers.length }}</p>
            <p class="muted-text" v-if="availableSelectableCount(lineup) !== lineup.availablePlayers?.length">Из них доступны для выбора: {{ availableSelectableCount(lineup) }}. Игроки с дисквалификацией заблокированы.</p>
            <p class="empty-text" v-else>Для этой команды сейчас нет доступных игроков для добавления в состав матча.</p>
            <p class="muted-text" v-if="suspendedAvailablePlayers(lineup).length">Недоступны: {{ suspendedAvailablePlayers(lineup).map((player) => player.playerName).join(', ') }}</p>

            <p class="error-text" v-if="lineupErrors[lineup.teamId]">{{ lineupErrors[lineup.teamId] }}</p>
            <p class="muted-text" v-else-if="lineupNotices[lineup.teamId]">{{ lineupNotices[lineup.teamId] }}</p>

            <div class="lineup-actions">
              <button
                class="btn-primary"
                type="button"
                @click="openAddPlayerModal(lineup.teamId)"
                :disabled="Boolean(lineupSaving[lineup.teamId])"
              >
                {{ lineup.players?.length ? 'Изменить состав' : 'Заполнить состав' }}
              </button>
            </div>
          </div>
        </article>
      </section>

      <article class="match-section referee-summary-card">
        <div class="section-head match-section-head">
          <div>
            <h3 class="section-title">Судейская бригада</h3>
            <p class="muted-text">Состав арбитров, закрепленный в протоколе матча.</p>
          </div>
        </div>

        <div class="referee-summary-grid">
          <article v-for="item in protocolRefereeCards" :key="item.key" class="referee-summary-item">
            <span class="muted-text referee-role-label">{{ item.label }}</span>
            <strong class="referee-summary-name">{{ item.name }}</strong>
            <span class="muted-text referee-summary-meta">{{ item.meta || 'Город не указан' }}</span>
          </article>
        </div>
      </article>

      <article class="match-section protocol-editor-card" v-if="showProtocolEditor">
        <div class="section-head match-section-head">
          <div>
            <h3 class="section-title">Протокол матча</h3>
            <p class="muted-text">Для обычного результата нужны обе заявки. При неявке укажите проигравшую команду и причину.</p>
            <RouterLink to="/help?role=referee" target="_blank" rel="noopener" class="help-context">Как заполнить протокол?</RouterLink>
          </div>
          <span class="muted-text">{{ protocolSaving ? 'Сохранение...' : protocolEditorRoleLabel }}</span>
        </div>

        <p class="error-text" v-if="protocolError">{{ protocolError }}</p>
        <p class="muted-text" v-else-if="protocolNotice">{{ protocolNotice }}</p>

        <p class="muted-text" v-if="!hasSubmittedLineups && canBypassLineupsForProtocol">Суперадминистратор может сохранить счёт без составов и статистики игроков.</p>
        <div class="protocol-referee-grid">
          <div v-for="{ key, label } in refereeSlots" :key="key" class="protocol-referee-field">
            <label class="protocol-referee-label" :for="key">{{ label }}</label>
            <div v-if="protocolDraft[key + 'Id'] === 'guest'" class="guest-referee">
              <input :id="key" v-model="protocolDraft[key + 'Name']" :aria-label="label + ' — ФИО'"
                :title="guestHint" :aria-description="guestHint" :disabled="protocolSaving"
                maxlength="150" autocomplete="off" placeholder="Фамилия Имя Отчество">
              <button type="button" :disabled="protocolSaving" :aria-label="label + ' — вернуться к списку'"
                title="Очистить ФИО и вернуться к списку" @click="changeReferee(key, '')">
                <UiIcon name="close" :size="16" />
              </button>
            </div>
            <select v-else :id="key" :value="protocolDraft[key + 'Id']" :disabled="protocolSaving"
              @change="changeReferee(key, $event.target.value)">
              <option value="">— не выбран —</option>
              <option v-for="referee in availableRefereeOptions" :key="referee.value" :value="referee.value">{{ referee.label }}</option>
              <option value="guest">Указать другого судью</option>
            </select>
          </div>
        </div>

        <div class="protocol-layout-top">
          <article class="protocol-side-card protocol-side-card-left">
            <h4 class="section-title">{{ match.homeTeam.name }}</h4>
            <label class="technical-defeat-toggle">
              <input
                :checked="protocolDraft.homeTechnicalDefeat"
                :disabled="protocolSaving"
                type="checkbox"
                @change="toggleTechnicalDefeat('home', $event.target.checked)"
              />
              <span>Тех. пор.</span>
            </label>
          </article>

          <article class="protocol-score-center">
            <div class="protocol-score-label">Счет</div>
            <div class="protocol-score-inputs">
              <input v-model.number="protocolDraft.homeScore" :disabled="protocolSaving || technicalOnly || isTechnicalDefeatDraft" min="0" type="number" class="score-square-input" />
              <span class="protocol-score-separator">:</span>
              <input v-model.number="protocolDraft.awayScore" :disabled="protocolSaving || technicalOnly || isTechnicalDefeatDraft" min="0" type="number" class="score-square-input" />
            </div>
          </article>

          <article class="protocol-side-card protocol-side-card-right">
            <h4 class="section-title">{{ match.awayTeam.name }}</h4>
            <label class="technical-defeat-toggle">
              <input
                :checked="protocolDraft.awayTechnicalDefeat"
                :disabled="protocolSaving"
                type="checkbox"
                @change="toggleTechnicalDefeat('away', $event.target.checked)"
              />
              <span>Тех. пор.</span>
            </label>
          </article>
        </div>

        <p class="muted-text protocol-score-hint">{{ protocolScoreHint }}</p>
        <label v-if="isTechnicalDefeatDraft" class="protocol-referee-field protocol-technical-reason">
          <span class="protocol-referee-label">Основание технического поражения</span>
          <input v-model="protocolDraft.notes" type="text" required :disabled="protocolSaving" placeholder="Например, команда не явилась на матч" />
        </label>

        <label v-if="isMobile" class="protocol-referee-field protocol-best-player">
          <span class="protocol-referee-label">Лучший игрок матча</span>
          <select v-model="protocolDraft.bestPlayerId" :disabled="protocolSaving">
            <option :value="null">Не выбран</option>
            <optgroup v-for="lineup in lineupCards" :key="lineup.teamId" :label="lineup.teamName">
              <option v-for="player in lineup.players || []" :key="player.playerId" :value="player.playerId">{{ lineupPlayerDisplayName(lineup, player) }}</option>
            </optgroup>
          </select>
        </label>

        <div class="protocol-editor-actions protocol-editor-actions-bottom">
          <button class="btn-ghost" type="button" @click="resetProtocolDraft" :disabled="protocolSaving">{{ correctingResult ? 'Отменить' : 'Сбросить' }}</button>
          <button v-if="!correctingResult" class="btn-primary" type="button" @click="saveProtocol(false)" :disabled="protocolSaving || (technicalOnly && !isTechnicalDefeatDraft)">{{ protocolSaving ? 'Сохранение...' : 'Сохранить' }}</button>
          <button class="btn-primary" type="button" @click="saveProtocol(true)" :disabled="protocolSaving || (technicalOnly && !isTechnicalDefeatDraft)">{{ correctingResult ? 'Сохранить исправление' : 'Подтвердить протокол' }}</button>
        </div>
      </article>

      <article class="match-section protocol-editor-card" v-else-if="canReopenVerifiedProtocol">
        <div class="section-head match-section-head">
          <div>
            <h3 class="section-title">Протокол матча</h3>
            <p class="muted-text">Протокол подтверждён. При повторном открытии результат временно исключается из статистики.</p>
            <p v-if="canCorrectResult" class="muted-text">Счёт и статистику можно исправить без снятия подтверждения. Посев сформированной сетки должен сохраниться.</p>
          </div>
          <span class="muted-text">SUPER_ADMIN</span>
        </div>

        <p class="error-text" v-if="protocolError">{{ protocolError }}</p>
        <p class="muted-text" v-else-if="protocolNotice">{{ protocolNotice }}</p>

        <div class="protocol-editor-actions protocol-editor-actions-bottom">
          <button v-if="canCorrectResult" class="btn-primary" type="button" @click="correctingResult = true" :disabled="protocolSaving">Исправить результат</button>
          <button class="btn-ghost" type="button" @click="reopenVerifiedProtocol" :disabled="protocolSaving">
            {{ protocolSaving ? 'Сохранение...' : 'Открыть повторно' }}
          </button>
        </div>
      </article>

      <div v-if="activeLineupForModal" class="modal-backdrop" @click.self="closeAddPlayerModal">
        <article class="card auth-modal team-rep-modal lineup-modal">
          <div class="toolbar auth-modal-head">
            <div>
              <h3 class="section-title">Состав на матч</h3>
              <RouterLink to="/help?role=team" target="_blank" rel="noopener" class="help-context">Как подать состав?</RouterLink>
              <p class="muted-text">{{ activeLineupForModal.teamName }} · {{ match.seasonName }}</p>
            </div>
            <button class="btn-ghost" type="button" @click="closeAddPlayerModal">Закрыть</button>
          </div>

          <div class="lineup-modal-body">
            <MatchDraftBanner
              v-if="pendingRosterDrafts[String(activeLineupForModal.teamId)]"
              :draft="pendingRosterDrafts[String(activeLineupForModal.teamId)]"
              title="Есть несохранённый черновик состава"
              :disabled="Boolean(lineupSaving[activeLineupForModal.teamId])"
              @restore="restoreSavedRoster(activeLineupForModal.teamId)"
              @discard="discardRosterDraft(activeLineupForModal.teamId)"
            />

            <div v-if="isMobile" class="mobile-roster">
              <p class="muted-text mobile-roster-hint">Выберите основу или запас. Повторное нажатие убирает игрока из состава.</p>
              <ul class="mobile-roster-list">
                <li
                  v-for="(player, index) in mobileRosterPlayers"
                  :key="player.playerId"
                  class="mobile-roster-player"
                  :class="{ 'is-starter': isSelected(selectedStarterPlayerIds, player), 'is-substitute': isSelected(selectedSubstitutePlayerIds, player), 'is-suspended': player.suspended }"
                >
                  <div class="mobile-roster-info">
                    <span class="mobile-roster-number">{{ player.jerseyNumber ?? player.shirtNumber ?? (index + 1) }}</span>
                    <div class="mobile-roster-name">
                      <strong>{{ lineupPlayerDisplayName(activeLineupForModal, player) }}</strong>
                      <span class="mobile-roster-status" :class="{ suspended: player.suspended }">
                        <template v-if="player.suspended">Дисквалифицирован: {{ player.suspensionReason || 'Игрок временно недоступен' }}</template>
                        <template v-else>Допущен<template v-if="player.isGoalkeeper"> · Вратарь</template></template>
                      </span>
                    </div>
                  </div>
                  <div class="mobile-roster-toggles" role="group" :aria-label="lineupPlayerDisplayName(activeLineupForModal, player)">
                    <button
                      type="button"
                      :aria-pressed="isSelected(selectedStarterPlayerIds, player)"
                      :disabled="Boolean(lineupSaving[activeLineupForModal.teamId]) || (player.suspended && !isSelected(selectedStarterPlayerIds, player))"
                      @click="toggleMobilePlayer(player, 'starter')"
                    >Основной</button>
                    <button
                      type="button"
                      :aria-pressed="isSelected(selectedSubstitutePlayerIds, player)"
                      :disabled="Boolean(lineupSaving[activeLineupForModal.teamId]) || (player.suspended && !isSelected(selectedSubstitutePlayerIds, player))"
                      @click="toggleMobilePlayer(player, 'substitute')"
                    >Запасной</button>
                  </div>
                </li>
              </ul>
              <p v-if="!mobileRosterPlayers.length" class="empty-text">Нет игроков для добавления в состав матча.</p>
            </div>

            <template v-else>
            <div class="lineup-selection-section">
              <div class="lineup-selection-head">
                <strong>Основной состав</strong>
                <span :class="{ 'is-complete': starterCountIsValid }">{{ selectedStarterPlayerIds.length }} / {{ requiredStarterCount }}</span>
              </div>
              <SearchableSelect
                v-model="selectedStarterPlayerIds"
                :options="starterPlayerOptions"
                multiple
                placeholder="Выберите основной состав"
                search-placeholder="Найдите игрока основного состава"
                empty-text="Игрок по такому ФИО не найден"
                multiple-summary-text="Выбрано основных"
                multiple-action-hint="Количество должно соответствовать формату сезона"
              />
            </div>

            <div class="lineup-selection-section">
              <div class="lineup-selection-head">
                <strong>Запасные</strong>
                <span class="is-complete">{{ selectedSubstitutePlayerIds.length }}</span>
              </div>
              <SearchableSelect
                v-model="selectedSubstitutePlayerIds"
                :options="substitutePlayerOptions"
                multiple
                placeholder="Выберите запасных"
                search-placeholder="Найдите запасного игрока"
                empty-text="Игрок по такому ФИО не найден"
                multiple-summary-text="Выбрано запасных"
                multiple-action-hint="Количество запасных не ограничено"
              />
            </div>

            </template>

            <div v-if="!isMobile && suspendedAvailablePlayers(activeLineupForModal).length" class="lineup-suspension-list">
              <p class="muted-text">Дисквалифицированы на этот матч:</p>
              <p v-for="player in suspendedAvailablePlayers(activeLineupForModal)" :key="`susp-${player.playerId}`" class="muted-text">
                {{ player.playerName }}: {{ player.suspensionReason || 'Игрок временно недоступен' }}
              </p>
            </div>

            <template v-if="isMobile">
              <div class="mobile-roster-summary">
                <p class="error-text" v-if="lineupErrors[activeLineupForModal.teamId]" role="alert">{{ lineupErrors[activeLineupForModal.teamId] }}</p>
                <div class="mobile-roster-summary-row">
                  <strong aria-live="polite">В основе: {{ selectedStarterPlayerIds.length }} / {{ requiredStarterCount }} · Запас: {{ selectedSubstitutePlayerIds.length }}</strong>
                  <button
                    class="btn-primary"
                    type="button"
                    @click="saveLineupSelection"
                    :disabled="Boolean(lineupSaving[activeLineupForModal.teamId]) || !starterCountIsValid"
                  >
                    {{ lineupSaving[activeLineupForModal.teamId] ? 'Сохранение...' : 'Сохранить состав' }}
                  </button>
                </div>
              </div>
            </template>
            <template v-else>
            <p class="error-text" v-if="lineupErrors[activeLineupForModal.teamId]">{{ lineupErrors[activeLineupForModal.teamId] }}</p>
            <p class="error-text" v-else-if="!starterCountIsValid">Выберите ровно {{ requiredStarterCount }} игроков основного состава.</p>

            <div class="lineup-actions">
              <button
                class="btn-primary"
                type="button"
                @click="saveLineupSelection"
                :disabled="Boolean(lineupSaving[activeLineupForModal.teamId]) || !starterCountIsValid"
              >
                {{ lineupSaving[activeLineupForModal.teamId] ? 'Сохранение...' : 'Сохранить состав' }}
              </button>
            </div>
            </template>
          </div>
        </article>
      </div>
    </article>
  </section>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, ref } from 'vue'
import MatchDraftBanner from '../components/MatchDraftBanner.vue'
import UiIcon from '../components/UiIcon.vue'
import VkShareMenu from '../components/VkShareMenu.vue'
import SearchableSelect from '../components/SearchableSelect.vue'
import { useMatchPage, refereeSlots } from '../composables/useMatchPage.js'

const guestHint = 'ФИО будет видно на странице матча и в PDF. Судья не добавится в список сезона.'

async function changeReferee(key, id) {
  protocolDraft.value[key + 'Id'] = id
  protocolDraft.value[key + 'Name'] = ''
  await nextTick()
  document.getElementById(key)?.focus()
}

const scoringFields = [
  { key: 'goals', label: 'Голы без пенальти', short: 'Г' },
  { key: 'penaltyGoals', label: 'Забитые пенальти', short: 'П+' },
  { key: 'missedPenalties', label: 'Незабитые пенальти', short: 'П−' },
  { key: 'ownGoals', label: 'Автоголы', short: 'АГ' },
]

const props = defineProps({
  timeZone: String,
})

const {
  match,
  loading,
  pageError,
  lineupSaving,
  lineupErrors,
  lineupNotices,
  selectedStarterPlayerIds,
  selectedSubstitutePlayerIds,
  protocolSaving,
  protocolError,
  protocolNotice,
  protocolDownloadError,
  downloadingProtocolPdf,
  protocolDraft,
  backLinkTarget,
  backLinkLabel,
  backLinkArrowLabel,
  lineupCards,
  activeLineupForModal,
  starterPlayerOptions,
  substitutePlayerOptions,
  requiredStarterCount,
  starterCountIsValid,
  hasSubmittedLineups,
  canBypassLineupsForProtocol,
  isVerifiedProtocol,
  canDownloadProtocol,
  canReopenVerifiedProtocol,
  correctingResult,
  canCorrectResult,
  showProtocolEditor,
  technicalOnly,
  isTechnicalDefeatDraft,
  protocolScoreHint,
  protocolEditorRoleLabel,
  availableRefereeOptions,
  protocolRefereeCards,
  downloadProtocolPdf,
  canEditLineup,
  openAddPlayerModal,
  closeAddPlayerModal,
  saveLineupSelection,
  resetProtocolDraft,
  saveProtocol,
  reopenVerifiedProtocol,
  toggleTechnicalDefeat,
  savedStatsFor,
  findOrCreateDraftPlayerStat,
  lineupPlayerDisplayName,
  lineupPlayerGroups,
  pendingProtocolDraft,
  pendingRosterDrafts,
  restoreProtocolDraft,
  discardProtocolDraft,
  restoreSavedRoster,
  discardRosterDraft,
  availableSelectableCount,
  suspendedAvailablePlayers,
  formatDateTime,
  matchStatusLabel,
  scheduleStatusLabel,
  matchScoreLabel,
  protocolResultLabel,
  lineupSubmittedLabel,
} = useMatchPage({
  timeZone: props.timeZone,
})

const vkMenu = ref(null)

const mobileQuery = typeof window !== 'undefined' && window.matchMedia ? window.matchMedia('(max-width: 1000px)') : null
const isMobile = ref(Boolean(mobileQuery?.matches))
function updateMobile(event) {
  isMobile.value = event.matches
}
mobileQuery?.addEventListener('change', updateMobile)
onBeforeUnmount(() => mobileQuery?.removeEventListener('change', updateMobile))

const mobileStatFields = [
  ...scoringFields,
  { key: 'yellowCards', label: 'Желтые карточки' },
  { key: 'redCards', label: 'Красные карточки' },
]
const protocolStatsDisabled = computed(() => protocolSaving.value || technicalOnly.value || isTechnicalDefeatDraft.value)

function statMax(stats, key) {
  if (key === 'yellowCards') return Number(stats.redCards) ? 1 : 2
  if (key === 'redCards') return 1
  return Infinity
}

function stepStat(lineup, player, key, delta) {
  if (protocolStatsDisabled.value) return
  const stats = findOrCreateDraftPlayerStat(lineup, player)
  const current = Number(stats[key])
  const base = Number.isFinite(current) ? Math.max(0, Math.floor(current)) : 0
  stats[key] = Math.min(statMax(stats, key), Math.max(0, base + delta))
}

const mobileRosterPlayers = computed(() => {
  const lineup = activeLineupForModal.value
  const players = new Map()
  for (const player of [...(lineup?.players || []), ...(lineup?.availablePlayers || [])]) {
    players.set(String(player.playerId), player)
  }
  return Array.from(players.values())
})

function isSelected(ids, player) {
  return ids.some((id) => String(id) === String(player.playerId))
}

function toggleMobilePlayer(player, role) {
  const lineup = activeLineupForModal.value
  if (!lineup || lineupSaving.value[lineup.teamId]) return
  const id = String(player.playerId)
  const target = role === 'starter' ? selectedStarterPlayerIds : selectedSubstitutePlayerIds
  const active = isSelected(target.value, player)
  if (player.suspended && !active) return
  selectedStarterPlayerIds.value = selectedStarterPlayerIds.value.map(String).filter((value) => value !== id)
  selectedSubstitutePlayerIds.value = selectedSubstitutePlayerIds.value.map(String).filter((value) => value !== id)
  if (!active) target.value = [...target.value, id]
}

function dismissalLabel(stats) {
  return stats.secondYellow ? 'Удаление за вторую ЖК' : 'Прямая красная карточка'
}
</script>

<style scoped src="../styles/pages/match.css"></style>
<style scoped>
.match-vk-actions {
  display: none;
}
@media (max-width: 768px), (hover: none) and (pointer: coarse) {
  .match-vk-actions {
    grid-column: 1 / -1;
    display: flex;
    justify-content: flex-end;
  }
}
</style>
