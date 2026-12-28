package com.footballstats.backend.service;

import com.footballstats.backend.domain.AppUser;
import com.footballstats.backend.domain.Player;
import com.footballstats.backend.domain.PlayerTeam;
import com.footballstats.backend.domain.RoleCode;
import com.footballstats.backend.domain.Season;
import com.footballstats.backend.domain.SeasonApplication;
import com.footballstats.backend.domain.SeasonApplicationPlayer;
import com.footballstats.backend.domain.SeasonApplicationStatus;
import com.footballstats.backend.domain.SeasonPlayer;
import com.footballstats.backend.domain.SeasonStatus;
import com.footballstats.backend.domain.Team;
import com.footballstats.backend.domain.UserRole;
import com.footballstats.backend.domain.UserTeamScope;
import com.footballstats.backend.repository.AppUserRepository;
import com.footballstats.backend.repository.PlayerRepository;
import com.footballstats.backend.repository.PlayerTeamRepository;
import com.footballstats.backend.repository.SeasonApplicationPlayerRepository;
import com.footballstats.backend.repository.SeasonApplicationRepository;
import com.footballstats.backend.repository.TeamRepository;
import com.footballstats.backend.repository.UserRoleRepository;
import com.footballstats.backend.repository.UserTeamScopeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class SeasonApplicationService {

    private final UserTeamScopeRepository userTeamScopeRepository;
    private final SeasonPlayerService seasonPlayerService;
    private final PlayerTeamRepository playerTeamRepository;
    private final PlayerRepository playerRepository;
    private final AppUserRepository appUserRepository;
    private final UserRoleRepository userRoleRepository;
    private final TeamRepository teamRepository;
    private final SeasonApplicationRepository seasonApplicationRepository;
    private final SeasonApplicationPlayerRepository seasonApplicationPlayerRepository;
    private final MediaAssetService mediaAssetService;
    private final NotificationEventService notificationEventService;
    private final SiteNotificationService siteNotificationService;

    public SeasonApplicationService(
        UserTeamScopeRepository userTeamScopeRepository,
        SeasonPlayerService seasonPlayerService,
        PlayerTeamRepository playerTeamRepository,
        PlayerRepository playerRepository,
        AppUserRepository appUserRepository,
        UserRoleRepository userRoleRepository,
        TeamRepository teamRepository,
        SeasonApplicationRepository seasonApplicationRepository,
        SeasonApplicationPlayerRepository seasonApplicationPlayerRepository,
        MediaAssetService mediaAssetService,
        NotificationEventService notificationEventService,
        SiteNotificationService siteNotificationService
    ) {
        this.userTeamScopeRepository = userTeamScopeRepository;
        this.seasonPlayerService = seasonPlayerService;
        this.playerTeamRepository = playerTeamRepository;
        this.playerRepository = playerRepository;
        this.appUserRepository = appUserRepository;
        this.userRoleRepository = userRoleRepository;
        this.teamRepository = teamRepository;
        this.seasonApplicationRepository = seasonApplicationRepository;
        this.seasonApplicationPlayerRepository = seasonApplicationPlayerRepository;
        this.mediaAssetService = mediaAssetService;
        this.notificationEventService = notificationEventService;
        this.siteNotificationService = siteNotificationService;
    }

    @Transactional(readOnly = true)
    public TeamRepService.TeamRepSeasonData toSeasonSummary(Long userId, Season season) {
        return toSeasonSummary(userId, null, season, false);
    }

    @Transactional(readOnly = true)
    public TeamRepService.TeamRepSeasonData toSeasonSummary(Long userId, Long requestedTeamId, Season season, boolean privilegedAccess) {
        TeamScopeContext context = requireApplicationScope(userId, requestedTeamId, privilegedAccess);
        SeasonApplication application = findApplication(context.teamId(), season.getId()).orElse(null);
        SeasonApplicationStatus applicationStatus = application == null ? SeasonApplicationStatus.DRAFT : application.getStatus();
        long selectedCount = application == null
            ? seasonPlayerService.countActiveSeasonPlayers(context.teamId(), season.getId())
            : seasonApplicationPlayerRepository.findAllDetailedByApplicationId(application.getId()).size();
        long rosterCount = playerTeamRepository.findCurrentRosterByTeamId(context.teamId()).size();
        return new TeamRepService.TeamRepSeasonData(
            season.getId(),
            season.getName(),
            season.getApplicationDeadline(),
            season.getStatus(),
            season.getMaxRosterSize(),
            season.getTransferWindowStartDate(),
            season.getTransferWindowEndDate(),
            isApplicationOpen(season) && isMutableStatus(applicationStatus),
            rosterCount,
            selectedCount,
            applicationStatus,
            application == null ? null : application.getSubmittedAt(),
            application == null ? null : application.getDecisionAt(),
            application == null ? null : application.getDecisionComment(),
            isSubmittable(season, selectedCount, applicationStatus)
        );
    }

    @Transactional(readOnly = true)
    public TeamRepService.TeamRepSeasonPlayersData getSeasonApplicationView(Long userId, Long seasonId) {
        return getSeasonApplicationView(userId, seasonId, null, false);
    }

    @Transactional(readOnly = true)
    public TeamRepService.TeamRepSeasonPlayersData getSeasonApplicationView(Long userId, Long seasonId, Long requestedTeamId, boolean privilegedAccess) {
        TeamScopeContext context = requireApplicationScope(userId, requestedTeamId, privilegedAccess);
        Season season = seasonPlayerService.getSeasonForTeam(context.teamId(), seasonId);
        SeasonApplication application = getOrCreateApplication(context, season, userId, false);
        List<TeamRepService.TeamRepSeasonPlayerData> players = buildDraftPlayers(context, season, application);
        List<Player> available = seasonPlayerService.listAvailablePlayersForSeason(context.teamId(), seasonId);
        Map<Long, String> availablePhotos = loadPlayerPhotos(available);
        List<TeamRepService.TeamRepAvailablePlayerData> availablePlayers = available.stream()
            .map(player -> toAvailablePlayerData(player, availablePhotos.get(player.getId())))
            .toList();
        long selectedCount = players.stream().filter(TeamRepService.TeamRepSeasonPlayerData::selectedForSeason).count();
        return new TeamRepService.TeamRepSeasonPlayersData(
            season.getId(),
            season.getName(),
            season.getApplicationDeadline(),
            season.getStatus(),
            season.getMaxRosterSize(),
            season.getTransferWindowStartDate(),
            season.getTransferWindowEndDate(),
            isApplicationOpen(season) && isMutableStatus(application.getStatus()),
            context.teamId(),
            context.teamName(),
            players,
            availablePlayers,
            application.getId(),
            application.getStatus(),
            application.getSubmittedAt(),
            application.getDecisionAt(),
            application.getDecisionComment(),
            isSubmittable(season, selectedCount, application.getStatus())
        );
    }

    @Transactional
    public TeamRepService.TeamRepSeasonPlayersData addPlayers(Long userId, Long seasonId, List<Long> playerIds) {
        return addPlayers(userId, seasonId, playerIds, null, false);
    }

    @Transactional
    public TeamRepService.TeamRepSeasonPlayersData addPlayers(Long userId, Long seasonId, List<Long> playerIds, Long requestedTeamId, boolean privilegedAccess) {
        TeamScopeContext context = requireApplicationScope(userId, requestedTeamId, privilegedAccess);
        Season season = seasonPlayerService.getSeasonForTeam(context.teamId(), seasonId);
        SeasonApplication application = getOrCreateApplication(context, season, userId, true);
        ensureEditableApplication(application, season);

        Set<Long> ids = new LinkedHashSet<>(playerIds == null ? List.of() : playerIds.stream().filter(java.util.Objects::nonNull).toList());
        Set<Long> existingIds = seasonApplicationPlayerRepository.findAllDetailedByApplicationId(application.getId()).stream()
            .map(item -> item.getPlayer().getId())
            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        long requestedSize = ids.stream().filter(id -> !existingIds.contains(id)).count();
        seasonPlayerService.validateFinalRosterSize(season, existingIds.size() + requestedSize);

        Set<Long> additions = new LinkedHashSet<>(ids);
        additions.removeAll(existingIds);
        seasonPlayerService.validateApplicants(seasonId, context.teamId(), additions);
        if (!additions.isEmpty() && application.getStatus() == SeasonApplicationStatus.APPROVED) {
            application.setSupplemental(true);
            application.setStatus(SeasonApplicationStatus.DRAFT);
            application.setDecisionComment(null);
        }
        for (Long playerId : additions) {
            Player player = playerRepository.findById(playerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Игрок не найден."));
            SeasonApplicationPlayer row = new SeasonApplicationPlayer();
            row.setApplication(application);
            row.setPlayer(player);
            row.setCreatedByUserId(userId);
            seasonApplicationPlayerRepository.save(row);
        }
        touch(application, userId);
        return getSeasonApplicationView(userId, seasonId, requestedTeamId, privilegedAccess);
    }

    @Transactional
    public TeamRepService.TeamRepSeasonPlayersData removePlayer(Long userId, Long seasonId, Long playerId) {
        return removePlayer(userId, seasonId, playerId, null, false);
    }

    @Transactional
    public TeamRepService.TeamRepSeasonPlayersData removePlayer(Long userId, Long seasonId, Long playerId, Long requestedTeamId, boolean privilegedAccess) {
        TeamScopeContext context = requireApplicationScope(userId, requestedTeamId, privilegedAccess);
        Season season = seasonPlayerService.getSeasonForTeam(context.teamId(), seasonId);
        SeasonApplication application = getOrCreateApplication(context, season, userId, true);
        ensureEditableApplication(application, season);
        List<SeasonApplicationPlayer> rows = seasonApplicationPlayerRepository.findAllDetailedByApplicationId(application.getId());
        SeasonApplicationPlayer target = rows.stream()
            .filter(item -> item.getPlayer().getId().equals(playerId))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Игрок не найден в сезонной заявке."));
        var active = seasonPlayerService.getActivePlayerIds(context.teamId(), seasonId);
        if (active.contains(playerId)) {
            seasonPlayerService.removeSeasonPlayer(context.teamId(), seasonId, playerId, userId);
        }
        seasonApplicationPlayerRepository.delete(target);
        if (application.isSupplemental() && rows.stream().filter(r -> r != target)
                .allMatch(r -> active.contains(r.getPlayer().getId()))) {
            application.setSupplemental(false);
            application.setStatus(SeasonApplicationStatus.APPROVED);
        }
        touch(application, userId);
        return getSeasonApplicationView(userId, seasonId, requestedTeamId, privilegedAccess);
    }

    @Transactional
    public TeamRepService.TeamRepSeasonPlayersData submit(Long userId, Long seasonId) {
        return submit(userId, seasonId, null, false);
    }

    @Transactional
    public TeamRepService.TeamRepSeasonPlayersData submit(Long userId, Long seasonId, Long requestedTeamId, boolean privilegedAccess) {
        TeamScopeContext context = requireApplicationScope(userId, requestedTeamId, privilegedAccess);
        Season season = seasonPlayerService.getSeasonForTeam(context.teamId(), seasonId);
        SeasonApplication application = getOrCreateApplication(context, season, userId, true);
        ensureEditableApplication(application, season);
        List<SeasonApplicationPlayer> rows = seasonApplicationPlayerRepository.findAllDetailedByApplicationId(application.getId());
        if (!isSubmittable(season, rows.size(), application.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Заявка пока не готова к отправке на проверку.");
        }

        var additions = candidates(application, rows);
        if (application.isSupplemental() && additions.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Нет новых игроков для дозаявки.");
        }
        seasonPlayerService.validateApplicants(seasonId, context.teamId(), additions);
        OffsetDateTime now = OffsetDateTime.now();
        AppUser representativeUser = appUserRepository.findById(userId).orElse(null);
        application.setStatus(SeasonApplicationStatus.SUBMITTED);
        application.setSubmittedAt(now);
        application.setDecisionAt(null);
        application.setDecisionByUserId(null);
        application.setDecisionComment(null);
        application.setRepresentativeUser(representativeUser);
        application.setUpdatedAt(now);
        application.setUpdatedByUserId(userId);
        seasonApplicationRepository.save(application);

        notifyReferees(application);
        return getSeasonApplicationView(userId, seasonId, requestedTeamId, privilegedAccess);
    }

    @Transactional(readOnly = true)
    public ReviewQueueData getReviewQueue(Long seasonId) {
        List<SeasonApplicationStatus> statuses = List.of(
            SeasonApplicationStatus.SUBMITTED,
            SeasonApplicationStatus.APPROVED
        );
        List<SeasonApplication> applications = seasonId == null
            ? seasonApplicationRepository.findAllDetailedByStatusInOrderBySubmittedAtDesc(statuses)
            : seasonApplicationRepository.findAllDetailedBySeasonIdAndStatusInOrderBySubmittedAtDesc(seasonId, statuses);

        Map<Long, Long> playerCounts = applications.isEmpty()
            ? Map.of()
            : seasonApplicationPlayerRepository.countByApplicationIds(applications.stream().map(SeasonApplication::getId).toList())
                .stream()
                .collect(java.util.stream.Collectors.toMap(
                    SeasonApplicationPlayerRepository.ApplicationPlayerCount::getApplicationId,
                    SeasonApplicationPlayerRepository.ApplicationPlayerCount::getPlayersCount
                ));
        List<ReviewItemData> items = applications.stream()
            .map(application -> {
                return new ReviewItemData(
                    application.getId(),
                    application.getSeason().getId(),
                    application.getSeason().getName(),
                    application.getTeam().getId(),
                    application.getTeam().getName(),
                    application.getStatus(),
                    application.getSubmittedAt(),
                    application.getDecisionAt(),
                    application.getDecisionComment(),
                    playerCounts.getOrDefault(application.getId(), 0L).intValue(),
                    application.getRepresentativeUser() == null ? null : application.getRepresentativeUser().getId(),
                    application.getRepresentativeUser() == null ? null : application.getRepresentativeUser().getName()
                );
            })
            .toList();
        return new ReviewQueueData(items);
    }

    @Transactional(readOnly = true)
    public ReviewDetailsData getReviewDetails(Long applicationId) {
        SeasonApplication application = seasonApplicationRepository.findDetailedById(applicationId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Сезонная заявка не найдена."));
        List<SeasonApplicationPlayer> applicationPlayers =
            seasonApplicationPlayerRepository.findAllDetailedByApplicationId(applicationId);
        Map<Long, String> photos = mediaAssetService.loadDataUrls(
            MediaAssetService.OWNER_PLAYER,
            applicationPlayers.stream().map(item -> item.getPlayer().getId()).toList(),
            MediaAssetService.KIND_PLAYER_PHOTO
        );
        var active = seasonPlayerService.getActivePlayerIds(application.getTeam().getId(), application.getSeason().getId());
        List<ReviewPlayerData> players = applicationPlayers.stream()
            .map(item -> new ReviewPlayerData(
                item.getPlayer().getId(),
                item.getPlayer().getFullName(),
                item.getPlayer().getBirthDate(),
                item.getPlayer().getResidence(),
                item.getPlayer().isGoalkeeper(),
                photos.get(item.getPlayer().getId()),
                active.contains(item.getPlayer().getId())
            ))
            .toList();
        return new ReviewDetailsData(
            application.getId(),
            application.getSeason().getId(),
            application.getSeason().getName(),
            application.getTeam().getId(),
            application.getTeam().getName(),
            application.getStatus(),
            application.getSubmittedAt(),
            application.getDecisionAt(),
            application.getDecisionComment(),
            application.getRepresentativeUser() == null ? null : application.getRepresentativeUser().getName(),
            players
        );
    }

    @Transactional
    @com.footballstats.backend.audit.AuditedAction(entity="APPLICATION",idParam="applicationId",action="APPLICATION_APPROVED",actorParam="reviewerUserId")
    public ReviewDetailsData approve(Long reviewerUserId, Long applicationId, String decisionComment) {
        SeasonApplication application = requireSubmittedApplication(applicationId);
        List<SeasonApplicationPlayer> rows = seasonApplicationPlayerRepository.findAllDetailedByApplicationId(applicationId);
        List<Long> playerIds = rows.stream().map(item -> item.getPlayer().getId()).toList();
        var additions = candidates(application, rows);
        if (rows.isEmpty() || (application.isSupplemental() && additions.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Нет игроков для согласования.");
        }
        // A transfer may have added a player while this list was being reviewed.
        var active = seasonPlayerService.getActivePlayerIds(application.getTeam().getId(), application.getSeason().getId());
        Set<Long> finalRoster = new LinkedHashSet<>(playerIds);
        finalRoster.addAll(active);
        seasonPlayerService.validateFinalRosterSize(application.getSeason(), finalRoster.size());
        seasonPlayerService.admitApplicants(application.getSeason().getId(), application.getTeam().getId(), additions, reviewerUserId);
        for (Long id : active) {
            if (playerIds.contains(id)) continue;
            var row = new SeasonApplicationPlayer();
            row.setApplication(application);
            row.setPlayer(playerRepository.getReferenceById(id));
            row.setCreatedByUserId(reviewerUserId);
            seasonApplicationPlayerRepository.save(row);
        }
        application.setSupplemental(false);
        seasonPlayerService.replaceSeasonPlayers(application.getTeam().getId(), application.getSeason().getId(), List.copyOf(finalRoster), reviewerUserId);
        setDecision(application, SeasonApplicationStatus.APPROVED, reviewerUserId, decisionComment);
        notifyRepresentative(application, SeasonApplicationStatus.APPROVED, decisionComment);
        return getReviewDetails(applicationId);
    }

    @Transactional
    @com.footballstats.backend.audit.AuditedAction(entity="APPLICATION",idParam="applicationId",action="APPLICATION_RETURNED",actorParam="reviewerUserId")
    public ReviewDetailsData returnToTeam(Long reviewerUserId, Long applicationId, String decisionComment) {
        SeasonApplication application = requireSubmittedApplication(applicationId);
        setDecision(application, SeasonApplicationStatus.RETURNED, reviewerUserId, normalizeDecisionComment(decisionComment));
        notifyRepresentative(application, SeasonApplicationStatus.RETURNED, decisionComment);
        return getReviewDetails(applicationId);
    }

    @Transactional
    @com.footballstats.backend.audit.AuditedAction(entity="APPLICATION",idParam="applicationId",action="APPLICATION_REJECTED",actorParam="reviewerUserId")
    public ReviewDetailsData reject(Long reviewerUserId, Long applicationId, String decisionComment) {
        SeasonApplication application = requireSubmittedApplication(applicationId);
        String normalizedComment = requireDecisionComment(decisionComment, "Для отклонения заявки нужно указать комментарий.");
        setDecision(application, SeasonApplicationStatus.REJECTED, reviewerUserId, normalizedComment);
        notifyRepresentative(application, SeasonApplicationStatus.REJECTED, normalizedComment);
        if (application.isSupplemental()) {
            var rows = seasonApplicationPlayerRepository.findAllDetailedByApplicationId(applicationId);
            var rejected = candidates(application, rows);
            seasonApplicationPlayerRepository.deleteAll(rows.stream()
                .filter(r -> rejected.contains(r.getPlayer().getId())).toList());
            application.setSupplemental(false);
            application.setStatus(SeasonApplicationStatus.APPROVED);
            application.setDecisionComment("Дозаявка отклонена. " + normalizedComment);
        }
        return getReviewDetails(applicationId);
    }

    private SeasonApplication requireSubmittedApplication(Long applicationId) {
        SeasonApplication application = seasonApplicationRepository.findDetailedByIdForUpdate(applicationId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Сезонная заявка не найдена."));
        if (application.getStatus() != SeasonApplicationStatus.SUBMITTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Заявка уже не находится на проверке.");
        }
        return application;
    }

    private void notifyReferees(SeasonApplication application) {
        List<AppUser> recipients = new java.util.ArrayList<>();
        for (UserRole role : userRoleRepository.findByRole_CodeAndActiveTrue(RoleCode.REFEREE)) {
            AppUser user = role.getUser();
            if (user != null && user.getEmail() != null && !user.getEmail().isBlank()) {
                recipients.add(user);
                notificationEventService.enqueueSeasonApplicationSubmittedToReferee(
                    user,
                    application.getTeam(),
                    application.getSeason(),
                    application.getId(),
                    application.getSubmittedAt()
                );
            }
        }
        if (!recipients.isEmpty()) siteNotificationService.notifySeasonApplicationSubmitted(application, recipients);
    }

    private void notifyRepresentative(SeasonApplication application, SeasonApplicationStatus status, String decisionComment) {
        AppUser representative = application.getRepresentativeUser();
        if (representative == null || representative.getEmail() == null || representative.getEmail().isBlank()) {
            return;
        }

        siteNotificationService.notifySeasonApplicationDecision(application, representative, decisionComment);

        if (status == SeasonApplicationStatus.APPROVED) {
            notificationEventService.enqueueSeasonApplicationApproved(
                representative, application.getSeason(), application.getId(), application.getDecisionAt()
            );
            return;
        }
        if (status == SeasonApplicationStatus.RETURNED) {
            notificationEventService.enqueueSeasonApplicationReturned(
                representative, application.getSeason(), decisionComment, application.getId(), application.getDecisionAt()
            );
            return;
        }
        if (status == SeasonApplicationStatus.REJECTED) {
            notificationEventService.enqueueSeasonApplicationRejected(
                representative, application.getSeason(), decisionComment, application.getId(), application.getDecisionAt()
            );
        }
    }

    private void setDecision(SeasonApplication application, SeasonApplicationStatus status, Long reviewerUserId, String decisionComment) {
        OffsetDateTime now = OffsetDateTime.now();
        application.setStatus(status);
        application.setDecisionAt(now);
        application.setDecisionByUserId(reviewerUserId);
        application.setDecisionComment(decisionComment);
        application.setUpdatedByUserId(reviewerUserId);
        application.setUpdatedAt(now);
        seasonApplicationRepository.save(application);
    }

    private String normalizeDecisionComment(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty()) {
            return "Комментарий не указан.";
        }
        return normalized;
    }

    private String requireDecisionComment(String value, String message) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return normalized;
    }

    private List<TeamRepService.TeamRepSeasonPlayerData> buildDraftPlayers(TeamScopeContext context, Season season, SeasonApplication application) {
        List<SeasonApplicationPlayer> rows = application.getId() == null ? List.of()
            : seasonApplicationPlayerRepository.findAllDetailedByApplicationId(application.getId());
        Set<Long> selectedIds = rows.stream().map(item -> item.getPlayer().getId())
            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        if (application.getId() == null) {
            selectedIds.addAll(seasonPlayerService.getActivePlayerIds(context.teamId(), season.getId()));
        }
        List<Player> rosterPlayers = playerTeamRepository.findCurrentRosterByTeamId(context.teamId()).stream()
            .map(PlayerTeam::getPlayer)
            .toList();
        Set<Long> rosterIds = rosterPlayers.stream().map(Player::getId).collect(java.util.stream.Collectors.toSet());
        List<Player> seasonPlayers = seasonPlayerService.listActiveSeasonPlayers(context.teamId(), season.getId()).stream()
            .map(SeasonPlayer::getPlayer)
            .toList();
        Set<Long> admitted = seasonPlayers.stream().map(Player::getId).collect(java.util.stream.Collectors.toSet());
        var visiblePlayers = java.util.stream.Stream.concat(seasonPlayers.stream(), rows.stream().map(SeasonApplicationPlayer::getPlayer))
            .distinct().toList();
        Map<Long, String> photos = loadPlayerPhotos(
            java.util.stream.Stream.concat(rosterPlayers.stream(), visiblePlayers.stream()).distinct().toList()
        );
        Map<Long, TeamRepService.TeamRepSeasonPlayerData> playersById = new LinkedHashMap<>();
        for (Player player : rosterPlayers) {
            playersById.put(
                player.getId(),
                toDraftPlayerData(player, selectedIds.contains(player.getId()), true, admitted.contains(player.getId()), photos.get(player.getId()))
            );
        }
        for (Player player : visiblePlayers) {
            playersById.put(player.getId(), toDraftPlayerData(
                player,
                selectedIds.contains(player.getId()),
                rosterIds.contains(player.getId()),
                admitted.contains(player.getId()),
                photos.get(player.getId())
            ));
        }
        return playersById.values().stream()
            .sorted(java.util.Comparator.comparing(TeamRepService.TeamRepSeasonPlayerData::fullName, String.CASE_INSENSITIVE_ORDER))
            .toList();
    }

    private TeamRepService.TeamRepSeasonPlayerData toDraftPlayerData(
        Player player,
        boolean selected,
        boolean inRoster,
        boolean admitted,
        String photoDataUrl
    ) {
        return new TeamRepService.TeamRepSeasonPlayerData(
            player.getId(),
            player.getFullName(),
            player.getBirthDate(),
            player.getResidence(),
            player.isGoalkeeper(),
            photoDataUrl,
            selected,
            inRoster,
            admitted
        );
    }

    private TeamRepService.TeamRepAvailablePlayerData toAvailablePlayerData(Player player, String photoDataUrl) {
        return new TeamRepService.TeamRepAvailablePlayerData(
            player.getId(),
            player.getFullName(),
            player.getBirthDate(),
            player.getResidence(),
            player.isGoalkeeper(),
            photoDataUrl
        );
    }

    private Map<Long, String> loadPlayerPhotos(List<Player> players) {
        return mediaAssetService.loadDataUrls(
            MediaAssetService.OWNER_PLAYER,
            players.stream().map(Player::getId).toList(),
            MediaAssetService.KIND_PLAYER_PHOTO
        );
    }

    private SeasonApplication getOrCreateApplication(TeamScopeContext context, Season season, Long actorUserId, boolean persistIfMissing) {
        return findApplication(context.teamId(), season.getId()).orElseGet(() -> {
            SeasonApplication application = new SeasonApplication();
            application.setSeason(season);
            application.setTeam(context.team());
            application.setStatus(SeasonApplicationStatus.DRAFT);
            application.setCreatedByUserId(actorUserId);
            application.setUpdatedByUserId(actorUserId);
            application.setRepresentativeUser(appUserRepository.findById(actorUserId).orElse(null));
            if (persistIfMissing) {
                SeasonApplication saved = seasonApplicationRepository.save(application);
                bootstrapFromActiveSeason(saved, context.teamId(), season.getId(), actorUserId);
                return saved;
            }
            return application;
        });
    }

    private void bootstrapFromActiveSeason(SeasonApplication application, Long teamId, Long seasonId, Long actorUserId) {
        List<SeasonPlayer> activePlayers = seasonPlayerService.listActiveSeasonPlayers(teamId, seasonId);
        for (SeasonPlayer seasonPlayer : activePlayers) {
            SeasonApplicationPlayer row = new SeasonApplicationPlayer();
            row.setApplication(application);
            row.setPlayer(seasonPlayer.getPlayer());
            row.setCreatedByUserId(actorUserId);
            seasonApplicationPlayerRepository.save(row);
        }
    }

    private java.util.Optional<SeasonApplication> findApplication(Long teamId, Long seasonId) {
        return seasonApplicationRepository.findDetailedBySeasonIdAndTeamId(seasonId, teamId);
    }

    private void ensureEditableApplication(SeasonApplication application, Season season) {
        if (!isMutableStatus(application.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Заявка в текущем статусе недоступна для редактирования.");
        }
        if (!isApplicationOpen(season)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Срок подачи сезонной заявки истек.");
        }
    }

    private Set<Long> candidates(SeasonApplication application, List<SeasonApplicationPlayer> rows) {
        Set<Long> ids = rows.stream().map(row -> row.getPlayer().getId())
            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        ids.removeAll(seasonPlayerService.getActivePlayerIds(application.getTeam().getId(), application.getSeason().getId()));
        return ids;
    }

    private boolean isEditableStatus(SeasonApplicationStatus status) {
        return status == SeasonApplicationStatus.DRAFT || status == SeasonApplicationStatus.RETURNED;
    }

    private boolean isMutableStatus(SeasonApplicationStatus status) {
        return status == SeasonApplicationStatus.DRAFT
            || status == SeasonApplicationStatus.RETURNED
            || status == SeasonApplicationStatus.APPROVED;
    }

    private boolean isSubmittable(Season season, long selectedPlayersCount, SeasonApplicationStatus status) {
        if (!isEditableStatus(status)) {
            return false;
        }
        if (!isApplicationOpen(season)) {
            return false;
        }
        if (selectedPlayersCount <= 0) {
            return false;
        }
        return season.getMaxRosterSize() == null || selectedPlayersCount <= season.getMaxRosterSize();
    }

    private boolean isApplicationOpen(Season season) {
        return season.getStatus() == SeasonStatus.ACTIVE
            && (season.getApplicationDeadline() == null || !LocalDate.now().isAfter(season.getApplicationDeadline()));
    }

    private void touch(SeasonApplication application, Long actorUserId) {
        application.setUpdatedByUserId(actorUserId);
        application.setUpdatedAt(OffsetDateTime.now());
        seasonApplicationRepository.save(application);
    }

    private TeamScopeContext requireApplicationScope(Long userId, Long requestedTeamId, boolean privilegedAccess) {
        if (privilegedAccess) {
            if (requestedTeamId == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Для режима SUPER_ADMIN нужно указать teamId.");
            }
            Team team = teamRepository.findById(requestedTeamId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Команда не найдена."));
            return new TeamScopeContext(team.getId(), team.getName(), team);
        }
        UserTeamScope scope = userTeamScopeRepository.requireCurrentScope(userId);
        if (!scope.isCanEditApplication()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Нет прав на редактирование заявки сезона.");
        }
        return new TeamScopeContext(scope.getTeam().getId(), scope.getTeam().getName(), scope.getTeam());
    }

    private record TeamScopeContext(Long teamId, String teamName, com.footballstats.backend.domain.Team team) {}

    public record ReviewQueueData(List<ReviewItemData> items) {}

    public record ReviewItemData(
        Long applicationId,
        Long seasonId,
        String seasonName,
        Long teamId,
        String teamName,
        SeasonApplicationStatus status,
        OffsetDateTime submittedAt,
        OffsetDateTime decisionAt,
        String decisionComment,
        int playersCount,
        Long representativeUserId,
        String representativeName
    ) {}

    public record ReviewDetailsData(
        Long applicationId,
        Long seasonId,
        String seasonName,
        Long teamId,
        String teamName,
        SeasonApplicationStatus status,
        OffsetDateTime submittedAt,
        OffsetDateTime decisionAt,
        String decisionComment,
        String representativeName,
        List<ReviewPlayerData> players
    ) {}

    public record ReviewPlayerData(
        Long id,
        String fullName,
        java.time.LocalDate birthDate,
        String residence,
        boolean isGoalkeeper,
        String photoDataUrl,
        boolean admitted
    ) {}
}
