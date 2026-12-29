package com.footballstats.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.footballstats.backend.domain.MatchEvent;
import com.footballstats.backend.domain.MatchEventType;
import com.footballstats.backend.domain.MatchLineup;
import com.footballstats.backend.domain.MatchLineupPlayer;
import com.footballstats.backend.domain.MatchProtocolExportSnapshot;
import com.footballstats.backend.domain.MatchProtocol;
import com.footballstats.backend.domain.MatchProtocolStatus;
import com.footballstats.backend.domain.Player;
import com.footballstats.backend.domain.PlayerTeam;
import com.footballstats.backend.domain.Referee;
import com.footballstats.backend.domain.Team;
import com.footballstats.backend.domain.TourMatch;
import com.footballstats.backend.repository.MatchEventRepository;
import com.footballstats.backend.repository.MatchProtocolExportSnapshotRepository;
import com.footballstats.backend.repository.MatchLineupPlayerRepository;
import com.footballstats.backend.repository.MatchLineupRepository;
import com.footballstats.backend.repository.MatchProtocolRepository;
import com.footballstats.backend.repository.PlayerRepository;
import com.footballstats.backend.repository.RefereeRepository;
import com.footballstats.backend.repository.SeasonRefereeRepository;
import com.footballstats.backend.repository.TourMatchRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

@Service
public class MatchProtocolService {

    private static final DateTimeFormatter EXPORT_FILE_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private static final TypeReference<List<SeasonProtocolExportRefereeData>> EXPORT_REFEREES_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<SeasonProtocolExportTeamData>> EXPORT_TEAMS_TYPE = new TypeReference<>() {};

    private final PlayoffProgressionService playoffs;
    private final TourMatchRepository tourMatchRepository;
    private final MatchProtocolRepository matchProtocolRepository;
    private final MatchProtocolExportSnapshotRepository matchProtocolExportSnapshotRepository;
    private final MatchEventRepository matchEventRepository;
    private final MatchLineupRepository matchLineupRepository;
    private final MatchLineupPlayerRepository matchLineupPlayerRepository;
    private final PlayerRepository playerRepository;
    private final RefereeRepository refereeRepository;
    private final SeasonRefereeRepository seasonRefereeRepository;
    private final AccessControlService accessControlService;
    private final SeasonPlayerService seasonPlayerService;
    private final SeasonStandingsService seasonStandingsService;
    private final SeasonDisciplineService seasonDisciplineService;
    private final ObjectMapper objectMapper;
    private final CompetitionService competitionService;
    private final CompetitionDisciplineService competitionDisciplineService;
    private final DisciplineNotificationService disciplineNotificationService;

    public MatchProtocolService(
        PlayoffProgressionService playoffs,
        TourMatchRepository tourMatchRepository,
        MatchProtocolRepository matchProtocolRepository,
        MatchProtocolExportSnapshotRepository matchProtocolExportSnapshotRepository,
        MatchEventRepository matchEventRepository,
        MatchLineupRepository matchLineupRepository,
        MatchLineupPlayerRepository matchLineupPlayerRepository,
        PlayerRepository playerRepository,
        RefereeRepository refereeRepository,
        SeasonRefereeRepository seasonRefereeRepository,
        AccessControlService accessControlService,
        SeasonPlayerService seasonPlayerService,
        SeasonStandingsService seasonStandingsService,
        SeasonDisciplineService seasonDisciplineService,
        ObjectMapper objectMapper,
        CompetitionService competitionService,
        CompetitionDisciplineService competitionDisciplineService,
        DisciplineNotificationService disciplineNotificationService
    ) {
        this.playoffs = playoffs;
        this.tourMatchRepository = tourMatchRepository;
        this.matchProtocolRepository = matchProtocolRepository;
        this.matchProtocolExportSnapshotRepository = matchProtocolExportSnapshotRepository;
        this.matchEventRepository = matchEventRepository;
        this.matchLineupRepository = matchLineupRepository;
        this.matchLineupPlayerRepository = matchLineupPlayerRepository;
        this.playerRepository = playerRepository;
        this.refereeRepository = refereeRepository;
        this.seasonRefereeRepository = seasonRefereeRepository;
        this.accessControlService = accessControlService;
        this.seasonPlayerService = seasonPlayerService;
        this.seasonStandingsService = seasonStandingsService;
        this.seasonDisciplineService = seasonDisciplineService;
        this.objectMapper = objectMapper;
        this.competitionService = competitionService;
        this.competitionDisciplineService = competitionDisciplineService;
        this.disciplineNotificationService = disciplineNotificationService;
    }

    @Transactional(readOnly = true)
    public MatchDetailsData getMatchDetails(Long matchId) {
        TourMatch match = getExistingDetailedMatch(matchId);
        MatchProtocol protocol = match.getProtocol();
        if (protocol == null) {
            protocol = new MatchProtocol();
            protocol.setMatch(match);
            protocol.setStatus(MatchProtocolStatus.SCHEDULED);
        }
        List<MatchEvent> events = matchEventRepository.findAllDetailedByMatchId(matchId);
        MatchLineupsData lineups = loadLineups(match);
        return new MatchDetailsData(match, protocol, events, lineups.homeLineup(), lineups.awayLineup(), loadSeasonReferees(match));
    }

    public record ProtocolSection(String key, String label) {
        static ProtocolSection of(TourMatch match) {
            var tour = match.getTour();
            var competition = tour.getCompetition();
            if (competition != null && competition.getType() == com.footballstats.backend.domain.CompetitionType.CUP) {
                return new ProtocolSection("cup-" + competition.getId(), "Кубок · " + competition.getName());
            }
            return SeasonPlayoffService.PLAYOFF_STAGE.equalsIgnoreCase(tour.getStageType())
                ? new ProtocolSection("playoff", "Плей-офф") : new ProtocolSection("regular", "Чемпионат");
        }
    }

    public record PendingProtocol(Long matchId, String tour, String home, String away,
                                  OffsetDateTime kickoffAt, MatchProtocolStatus status) {}
    public record ProtocolSummary(String key, String label, int total, int verified, List<PendingProtocol> pending) {}

    private boolean verified(TourMatch match) {
        return match.getProtocol() != null && match.getProtocol().getStatus() == MatchProtocolStatus.VERIFIED;
    }

    @Transactional(readOnly = true)
    public List<ProtocolSummary> protocolSummary(Long seasonId) {
        var sections = tourMatchRepository.findProtocolMatches(seasonId).stream()
            .collect(java.util.stream.Collectors.groupingBy(ProtocolSection::of, LinkedHashMap::new,
                java.util.stream.Collectors.toList()));
        return sections.entrySet().stream().map(entry -> {
            var section = entry.getKey();
            var matches = entry.getValue();
            var pending = matches.stream().filter(match -> !verified(match))
                .map(match -> new PendingProtocol(match.getId(), match.getTour().getName(),
                    match.getHomeTeam().getName(), match.getAwayTeam().getName(), match.getKickoffAt(),
                    match.getProtocol() == null ? MatchProtocolStatus.SCHEDULED : match.getProtocol().getStatus()))
                .toList();
            return new ProtocolSummary(section.key(), section.label(), matches.size(), matches.size()-pending.size(), pending);
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<SeasonProtocolExportMatchData> getSeasonProtocolExportMatches(Long seasonId, String section) {
        var matches = tourMatchRepository.findProtocolMatches(seasonId).stream()
            .filter(match -> section == null || ProtocolSection.of(match).key().equals(section))
            .filter(this::verified).toList();
        if (matches.isEmpty()) return List.of();
        var specialEvents = matchEventRepository.findByMatch_IdInAndEventTypeIn(
            matches.stream().map(TourMatch::getId).toList(), PDF_EVENT_TYPES
        ).stream().collect(java.util.stream.Collectors.groupingBy(event -> event.getMatch().getId()));
        var snapshots = matchProtocolExportSnapshotRepository.findAllBySeasonIdOrderByExportOrder(seasonId).stream()
            .collect(java.util.stream.Collectors.toMap(MatchProtocolExportSnapshot::getMatchId, item -> item));
        return matches.stream().map(match -> {
            var snapshot = snapshots.get(match.getId());
            return snapshot == null ? toSeasonProtocolExportMatchData(getMatchDetails(match.getId()))
                : toSeasonProtocolExportMatchData(snapshot, match, specialEvents.getOrDefault(match.getId(), List.of()));
        }).toList();
    }

    @Transactional
    public SeasonProtocolExportMatchData getVerifiedMatchProtocolExport(Long matchId) {
        MatchProtocolExportSnapshot snapshot = matchProtocolExportSnapshotRepository.findByMatchId(matchId).orElse(null);
        if (snapshot != null) {
            return toSeasonProtocolExportMatchData(snapshot, getExistingDetailedMatch(matchId),
                matchEventRepository.findByMatch_IdInAndEventTypeIn(List.of(matchId), PDF_EVENT_TYPES));
        }

        MatchDetailsData data = getMatchDetails(matchId);
        if (data.protocol().getStatus() != MatchProtocolStatus.VERIFIED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Скачать PDF можно только для подтвержденного протокола.");
        }

        return toSeasonProtocolExportMatchData(data);
    }

    public record GuestReferees(String chief, String first, String second) {}

    @Transactional
    @com.footballstats.backend.audit.AuditedAction(entity="PROTOCOL",idParam="matchId",action="PROTOCOL_UPDATED",actorParam="actorUserId")
    public MatchDetailsData upsertProtocol(
        Long matchId,
        MatchProtocolStatus status,
        Integer homeScore,
        Integer awayScore,
        Boolean homeTechnicalDefeat,
        Boolean awayTechnicalDefeat,
        Long bestPlayerId,
        Long chiefRefereeId,
        Long assistantRefereeOneId,
        Long assistantRefereeTwoId,
        String notes,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        List<PlayerProtocolStatDraft> playerStatDrafts,
        Long actorUserId,
        boolean superAdmin
    ) {
        return upsertProtocol(matchId, status, homeScore, awayScore, homeTechnicalDefeat, awayTechnicalDefeat,
            bestPlayerId, chiefRefereeId, assistantRefereeOneId, assistantRefereeTwoId, notes, startedAt,
            finishedAt, playerStatDrafts, actorUserId, superAdmin, new GuestReferees(null, null, null));
    }

    @Transactional
    @com.footballstats.backend.audit.AuditedAction(entity="PROTOCOL",idParam="matchId",action="PROTOCOL_UPDATED",actorParam="actorUserId")
    public MatchDetailsData upsertProtocol(
        Long matchId,
        MatchProtocolStatus status,
        Integer homeScore,
        Integer awayScore,
        Boolean homeTechnicalDefeat,
        Boolean awayTechnicalDefeat,
        Long bestPlayerId,
        Long chiefRefereeId,
        Long assistantRefereeOneId,
        Long assistantRefereeTwoId,
        String notes,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        List<PlayerProtocolStatDraft> playerStatDrafts,
        Long actorUserId,
        boolean superAdmin,
        GuestReferees guests
    ) {
        TourMatch match = getExistingDetailedMatch(matchId);
        match.getTour().getSeason().requireEditable();
        if (match.getScheduleStatus() == com.footballstats.backend.domain.MatchScheduleStatus.CANCELLED) {
            throw new IllegalArgumentException("Нельзя заполнять протокол отменённого матча.");
        }
        MatchProtocol protocol = getOrCreateProtocol(match, actorUserId);
        if (!superAdmin && protocol.getStatus() == MatchProtocolStatus.VERIFIED) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Подтвержденный протокол может изменять только супер администратор.");
        }
        MatchProtocolStatus previousStatus = protocol.getStatus();
        MatchProtocolStatus nextStatus = status == null ? MatchProtocolStatus.SCHEDULED : status;
        boolean allowSuperAdminScoreOnlyProtocol = canUseSuperAdminScoreOnlyProtocol(superAdmin, playerStatDrafts);

        boolean homeTech = Boolean.TRUE.equals(homeTechnicalDefeat);
        boolean awayTech = Boolean.TRUE.equals(awayTechnicalDefeat);
        validateTechnicalDefeat(homeTech, awayTech);
        if ((homeTech || awayTech) && normalizeNullable(notes) == null) {
            throw new IllegalArgumentException("Для технического результата укажите основание в примечании протокола.");
        }

        validateRequiredLineupsForProtocolStatus(match, nextStatus, allowSuperAdminScoreOnlyProtocol || homeTech || awayTech);

        if (nextStatus == MatchProtocolStatus.VERIFIED && !homeTech && !awayTech) {
            validateSuspensions(match);
        }

        Player bestPlayer = bestPlayerId == null ? null : matchLineupPlayerRepository.findAllDetailedByMatchId(matchId).stream()
            .map(MatchLineupPlayer::getPlayer)
            .filter(player -> bestPlayerId.equals(player.getId()))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Лучший игрок должен быть включён в заявку матча."));
        List<PlayerProtocolStatDraft> normalizedPlayerStats = allowSuperAdminScoreOnlyProtocol
            ? List.of()
            : normalizePlayerStats(match, playerStatDrafts);
        ProtocolScoreData scoreData = resolveProtocolScore(
            match,
            homeScore,
            awayScore,
            homeTech,
            awayTech,
            normalizedPlayerStats,
            allowSuperAdminScoreOnlyProtocol
        );

        if (previousStatus == MatchProtocolStatus.VERIFIED && (nextStatus != MatchProtocolStatus.VERIFIED
                || !java.util.Objects.equals(protocol.getHomeScore(), scoreData.homeScore())
                || !java.util.Objects.equals(protocol.getAwayScore(), scoreData.awayScore()))) {
            invalidateResult(match);
        }

        matchEventRepository.deleteByMatch_Id(matchId);

        List<MatchEventDraft> drafts = homeTech || awayTech ? List.of() : buildEventDraftsFromPlayerStats(normalizedPlayerStats);
        for (int index = 0; index < drafts.size(); index += 1) {
            MatchEventDraft draft = drafts.get(index);
            MatchEvent event = new MatchEvent();
            event.setMatch(match);
            event.setTeam(resolveEventTeam(match, draft.teamId()));
            event.setPlayer(resolvePlayer(draft.playerId()));
            event.setRelatedPlayer(resolvePlayer(draft.relatedPlayerId()));
            event.setEventType(draft.eventType());
            event.setMinute(Math.max(0, draft.minute()));
            event.setExtraMinute(draft.extraMinute());
            event.setValueText(normalizeNullable(draft.valueText()));
            event.setSortOrder(draft.sortOrder() == null ? index + 1 : draft.sortOrder());
            event.setCreatedByUserId(actorUserId);
            event.setUpdatedByUserId(actorUserId);
            event.setUpdatedAt(OffsetDateTime.now());
            matchEventRepository.save(event);
        }

        List<MatchEvent> persistedEvents = matchEventRepository.findAllDetailedByMatchId(matchId);

        protocol.setStatus(nextStatus);
        protocol.setHomeScore(scoreData.homeScore());
        protocol.setAwayScore(scoreData.awayScore());
        protocol.setHomeTechnicalDefeat(homeTech);
        protocol.setAwayTechnicalDefeat(awayTech);
        protocol.setBestPlayer(bestPlayer);
        RefereeAssignments refereeAssignments = resolveRefereeAssignments(match, chiefRefereeId, assistantRefereeOneId, assistantRefereeTwoId);
        Set<String> occupied = new HashSet<>();
        for (Referee assigned : new Referee[]{refereeAssignments.chiefReferee(),
                refereeAssignments.assistantRefereeOne(), refereeAssignments.assistantRefereeTwo()}) {
            if (assigned != null) occupied.add(refereeKey(assigned.getFullName()));
        }
        protocol.setChiefRefereeName(guestName(guests.chief(), chiefRefereeId, occupied));
        protocol.setAssistantRefereeOneName(guestName(guests.first(), assistantRefereeOneId, occupied));
        protocol.setAssistantRefereeTwoName(guestName(guests.second(), assistantRefereeTwoId, occupied));
        protocol.setChiefReferee(refereeAssignments.chiefReferee());
        protocol.setAssistantRefereeOne(refereeAssignments.assistantRefereeOne());
        protocol.setAssistantRefereeTwo(refereeAssignments.assistantRefereeTwo());
        protocol.setNotes(normalizeNullable(notes));
        protocol.setStartedAt(startedAt);
        protocol.setFinishedAt(finishedAt);
        protocol.setUpdatedByUserId(actorUserId);
        protocol.setUpdatedAt(OffsetDateTime.now());
        matchProtocolRepository.save(protocol);

        if (protocol.getStatus() == MatchProtocolStatus.VERIFIED) {
            match.setScheduleStatus(homeTech || awayTech
                ? com.footballstats.backend.domain.MatchScheduleStatus.TECHNICAL_RESULT
                : com.footballstats.backend.domain.MatchScheduleStatus.COMPLETED);
            if (homeTech || awayTech) match.setScheduleChangeReason(normalizeNullable(notes));
            match.setUpdatedByUserId(actorUserId);
            match.setUpdatedAt(OffsetDateTime.now());
            tourMatchRepository.save(match);
        } else if (previousStatus == MatchProtocolStatus.VERIFIED) {
            match.setScheduleStatus(match.getOriginalKickoffAt() == null
                ? com.footballstats.backend.domain.MatchScheduleStatus.SCHEDULED
                : com.footballstats.backend.domain.MatchScheduleStatus.RESCHEDULED);
            tourMatchRepository.save(match);
        }

        if (protocol.getStatus() == MatchProtocolStatus.VERIFIED) {
            if (isCupMatch(match)) competitionService.refreshCupAfterMatch(matchId);
            else playoffs.verified(match, protocol);
        }

        if (previousStatus == MatchProtocolStatus.VERIFIED || protocol.getStatus() == MatchProtocolStatus.VERIFIED) {
            seasonStandingsService.recalculateSeasonStandings(match.getTour().getSeason().getId(), actorUserId);
        }

        if (protocol.getStatus() == MatchProtocolStatus.VERIFIED) {
            disciplineNotificationService.notifySuspensionsCausedBy(match, actorUserId);
        }

        TourMatch refreshedMatch = getExistingDetailedMatch(matchId);
        MatchLineupsData lineups = loadLineups(refreshedMatch);
        MatchDetailsData result = new MatchDetailsData(
            refreshedMatch,
            protocol,
            persistedEvents,
            lineups.homeLineup(),
            lineups.awayLineup(),
            loadSeasonReferees(refreshedMatch)
        );
        syncSeasonProtocolExportSnapshot(result);
        return result;
    }

    @Transactional
    @com.footballstats.backend.audit.AuditedAction(entity="PROTOCOL",idParam="matchId",action="PROTOCOL_REOPENED",actorParam="actorUserId")
    public MatchDetailsData reopenVerifiedProtocol(Long matchId, Long actorUserId) {
        TourMatch match = getExistingDetailedMatch(matchId);
        match.getTour().getSeason().requireEditable();
        MatchProtocol protocol = match.getProtocol();

        if (protocol == null || protocol.getStatus() != MatchProtocolStatus.VERIFIED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Повторно открыть можно только подтвержденный протокол.");
        }

        invalidateResult(match);
        protocol.setStatus(MatchProtocolStatus.FINISHED);
        protocol.setUpdatedByUserId(actorUserId);
        protocol.setUpdatedAt(OffsetDateTime.now());
        matchProtocolRepository.save(protocol);

        match.setScheduleStatus(match.getOriginalKickoffAt() == null
            ? com.footballstats.backend.domain.MatchScheduleStatus.SCHEDULED
            : com.footballstats.backend.domain.MatchScheduleStatus.RESCHEDULED);
        match.setUpdatedByUserId(actorUserId);
        match.setUpdatedAt(OffsetDateTime.now());
        tourMatchRepository.save(match);

        matchProtocolExportSnapshotRepository.deleteByMatchId(matchId);

        seasonStandingsService.recalculateSeasonStandings(match.getTour().getSeason().getId(), actorUserId);

        return getMatchDetails(matchId);
    }

    @Transactional
    public MatchDetailsData upsertLineup(
        Long matchId,
        Long teamId,
        List<Long> starterPlayerIds,
        List<Long> substitutePlayerIds,
        Long actorUserId,
        boolean superAdmin
    ) {
        TourMatch match = getExistingDetailedMatch(matchId);
        match.getTour().getSeason().requireEditable();
        if (match.getScheduleStatus() == com.footballstats.backend.domain.MatchScheduleStatus.CANCELLED) {
            throw new IllegalArgumentException("Нельзя подавать состав на отменённый матч.");
        }
        if (match.getProtocol() != null && match.getProtocol().getStatus() == MatchProtocolStatus.VERIFIED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Для изменения состава сначала откройте подтверждённый протокол.");
        }
        Team lineupTeam = resolveLineupTeam(match, teamId);

        if (!superAdmin && !accessControlService.hasTeamPermission(actorUserId, lineupTeam.getId(), "ROSTER_EDIT")) {
            throw new AccessDeniedException("Нет прав подавать состав этой команды.");
        }

        Long seasonId = match.getTour().getSeason().getId();
        var suspendedPlayers = suspendedForMatch(match);
        Map<Long, Player> eligiblePlayers = new LinkedHashMap<>();
        if (isCupMatch(match)) {
            for (Player player : competitionService.eligiblePlayers(seasonId, match.getTour().getCompetition().getId(), lineupTeam.getId())) {
                eligiblePlayers.put(player.getId(), player);
            }
        } else {
            for (PlayerTeam playerTeam : seasonPlayerService.listEligibleRosterMemberships(lineupTeam.getId(), seasonId)) {
                eligiblePlayers.put(playerTeam.getPlayer().getId(), playerTeam.getPlayer());
            }
        }

        List<Long> normalizedStarterIds = starterPlayerIds == null ? List.of() : starterPlayerIds.stream()
            .filter(id -> id != null)
            .toList();
        List<Long> normalizedSubstituteIds = substitutePlayerIds == null ? List.of() : substitutePlayerIds.stream()
            .filter(id -> id != null)
            .toList();
        int requiredStarters = isCupMatch(match)
            ? match.getTour().getCompetition().getPlayersOnField()
            : match.getTour().getSeason().getPlayersOnField();
        if (normalizedStarterIds.size() != requiredStarters) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Основной состав должен содержать ровно " + requiredStarters + " игроков."
            );
        }
        List<Long> normalizedIds = new java.util.ArrayList<>(normalizedStarterIds);
        normalizedIds.addAll(normalizedSubstituteIds);
        Integer matchRosterLimit = isCupMatch(match) ? match.getTour().getCompetition().getMatchRosterSize() : null;
        if (matchRosterLimit != null && normalizedIds.size() > matchRosterLimit) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "В протокол Кубка можно включить не более " + matchRosterLimit + " игроков.");
        }
        Set<Long> uniqueIds = new HashSet<>();
        for (Long playerId : normalizedIds) {
            if (!uniqueIds.add(playerId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Игрок не может повторяться в заявке.");
            }
            if (!eligiblePlayers.containsKey(playerId)) {
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "В заявку можно добавлять только игроков команды, заявленных на сезон матча."
                );
            }
            if (suspendedPlayers.containsKey(playerId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, suspendedPlayers.get(playerId).reason());
            }
        }

        MatchLineup lineup = matchLineupRepository.findByMatch_IdAndTeam_Id(matchId, lineupTeam.getId()).orElse(null);
        OffsetDateTime now = OffsetDateTime.now();
        if (lineup == null) {
            lineup = new MatchLineup();
            lineup.setMatch(match);
            lineup.setTeam(lineupTeam);
            lineup.setCreatedAt(now);
        } else {
            matchLineupPlayerRepository.deleteByLineup_Id(lineup.getId());
            matchLineupPlayerRepository.flush();
        }
        lineup.setSubmittedByUserId(actorUserId);
        lineup.setUpdatedByUserId(actorUserId);
        lineup.setSubmittedAt(now);
        lineup.setUpdatedAt(now);
        MatchLineup savedLineup = matchLineupRepository.save(lineup);

        for (int index = 0; index < normalizedIds.size(); index += 1) {
            Long playerId = normalizedIds.get(index);
            MatchLineupPlayer lineupPlayer = new MatchLineupPlayer();
            lineupPlayer.setLineup(savedLineup);
            lineupPlayer.setPlayer(eligiblePlayers.get(playerId));
            lineupPlayer.setSortOrder(index + 1);
            lineupPlayer.setStarter(index < normalizedStarterIds.size());
            lineupPlayer.setCreatedByUserId(actorUserId);
            lineupPlayer.setUpdatedByUserId(actorUserId);
            lineupPlayer.setCreatedAt(now);
            lineupPlayer.setUpdatedAt(now);
            matchLineupPlayerRepository.save(lineupPlayer);
        }

        syncProtocolStatusAfterLineupChange(match, actorUserId);
        return getMatchDetails(matchId);
    }

    @Transactional
    public MatchProtocol initializeProtocol(TourMatch match, Long actorUserId) {
        return getOrCreateProtocol(match, actorUserId);
    }

    private MatchProtocol getOrCreateProtocol(TourMatch match, Long actorUserId) {
        MatchProtocol existing = matchProtocolRepository.findDetailedByMatchId(match.getId()).orElse(null);
        if (existing != null) {
            return existing;
        }

        MatchProtocol protocol = new MatchProtocol();
        protocol.setMatch(match);
        protocol.setStatus(MatchProtocolStatus.SCHEDULED);
        protocol.setCreatedByUserId(actorUserId);
        protocol.setUpdatedByUserId(actorUserId);
        protocol.setCreatedAt(OffsetDateTime.now());
        protocol.setUpdatedAt(OffsetDateTime.now());
        return matchProtocolRepository.save(protocol);
    }

    private TourMatch getExistingDetailedMatch(Long matchId) {
        return tourMatchRepository.findDetailedById(matchId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Матч не найден."));
    }

    private Player resolvePlayer(Long playerId) {
        if (playerId == null) {
            return null;
        }
        return playerRepository.findById(playerId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Игрок протокола не найден."));
    }

    private String refereeKey(String name) {
        return name.strip().replaceAll("(?U)\\s+", " ").toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
    }

    private String guestName(String raw, Long registeredId, Set<String> occupied) {
        if (raw == null) return null;
        String name = raw.replaceAll("(?U)\\s+", " ").strip();
        if (registeredId != null) throw new IllegalArgumentException("Выберите судью из списка или укажите ФИО вручную.");
        if (name.isEmpty() || name.length() > 150 || name.codePoints().noneMatch(Character::isLetter)
            || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Укажите ФИО судьи длиной до 150 символов.");
        }
        if (!occupied.add(refereeKey(name))) {
            throw new IllegalArgumentException("Один судья не может занимать две позиции в матче.");
        }
        return name;
    }

    private Referee resolveSeasonReferee(TourMatch match, Long refereeId) {
        if (refereeId == null) {
            return null;
        }
        boolean assignedToSeason = seasonRefereeRepository.existsBySeason_IdAndReferee_Id(match.getTour().getSeason().getId(), refereeId);
        if (!assignedToSeason) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Судья не привязан к сезону этого матча.");
        }
        return refereeRepository.findById(refereeId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Судья не найден."));
    }

    private RefereeAssignments resolveRefereeAssignments(
        TourMatch match,
        Long chiefRefereeId,
        Long assistantRefereeOneId,
        Long assistantRefereeTwoId
    ) {
        Referee chiefReferee = resolveSeasonReferee(match, chiefRefereeId);
        Referee assistantRefereeOne = resolveSeasonReferee(match, assistantRefereeOneId);
        Referee assistantRefereeTwo = resolveSeasonReferee(match, assistantRefereeTwoId);

        Set<Long> uniqueRefereeIds = new HashSet<>();
        validateUniqueReferee(uniqueRefereeIds, chiefReferee);
        validateUniqueReferee(uniqueRefereeIds, assistantRefereeOne);
        validateUniqueReferee(uniqueRefereeIds, assistantRefereeTwo);

        return new RefereeAssignments(chiefReferee, assistantRefereeOne, assistantRefereeTwo);
    }

    private void validateUniqueReferee(Set<Long> uniqueRefereeIds, Referee referee) {
        if (referee == null) {
            return;
        }
        if (!uniqueRefereeIds.add(referee.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Одного и того же судью нельзя назначить на несколько ролей в матче.");
        }
    }

    private List<Referee> loadSeasonReferees(TourMatch match) {
        return seasonRefereeRepository.findAllBySeasonIdOrderByRefereeFullNameAsc(match.getTour().getSeason().getId()).stream()
            .map(seasonReferee -> seasonReferee.getReferee())
            .toList();
    }

    private Team resolveEventTeam(TourMatch match, Long teamId) {
        if (teamId == null) {
            return null;
        }

        if (teamId.equals(match.getHomeTeam().getId())) {
            return match.getHomeTeam();
        }
        if (teamId.equals(match.getAwayTeam().getId())) {
            return match.getAwayTeam();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Команда события не относится к матчу.");
    }

    private Team resolveLineupTeam(TourMatch match, Long teamId) {
        Team team = resolveEventTeam(match, teamId);
        if (team == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Команда заявки обязательна.");
        }
        return team;
    }

    private Map<Long, SeasonDisciplineService.PlayerMatchDiscipline> suspendedForMatch(TourMatch match) {
        return isCupMatch(match)
            ? competitionDisciplineService.suspendedForMatch(match.getTour().getCompetition().getId(), match.getId())
            : seasonDisciplineService.getSuspendedPlayersForMatch(match.getTour().getSeason().getId(), match.getId());
    }

    private void validateSuspensions(TourMatch match) {
        var entries = matchLineupPlayerRepository.findAllDetailedByMatchId(match.getId());
        if (entries.isEmpty()) return;
        var suspended = suspendedForMatch(match);
        for (var entry : entries) {
            var ban = suspended.get(entry.getPlayer().getId());
            if (ban != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    entry.getPlayer().getFullName() + ". " + ban.reason()
                        + " Исправьте состав или проверьте решение в дисциплинарном центре.");
            }
        }
    }

    private MatchLineupsData loadLineups(TourMatch match) {
        Long matchId = match.getId();
        Long seasonId = match.getTour().getSeason().getId();
        var suspendedPlayers = suspendedForMatch(match);

        Map<Long, List<MatchLineupPlayer>> playersByTeamId = new LinkedHashMap<>();
        for (MatchLineupPlayer lineupPlayer : matchLineupPlayerRepository.findAllDetailedByMatchId(matchId)) {
            Long teamId = lineupPlayer.getLineup().getTeam().getId();
            playersByTeamId.computeIfAbsent(teamId, ignored -> new ArrayList<>()).add(lineupPlayer);
        }

        Map<Long, MatchLineup> lineupsByTeamId = new LinkedHashMap<>();
        for (MatchLineup lineup : matchLineupRepository.findAllDetailedByMatchId(matchId)) {
            lineupsByTeamId.put(lineup.getTeam().getId(), lineup);
        }

        TeamLineupData homeLineup = buildLineupData(match, match.getHomeTeam(), seasonId, lineupsByTeamId, playersByTeamId, suspendedPlayers);
        TeamLineupData awayLineup = buildLineupData(match, match.getAwayTeam(), seasonId, lineupsByTeamId, playersByTeamId, suspendedPlayers);
        return new MatchLineupsData(homeLineup, awayLineup);
    }

    private SeasonProtocolExportMatchData toSeasonProtocolExportMatchData(MatchDetailsData data) {
        Map<String, ProtocolPlayerStats> statsByPlayerKey = buildProtocolPlayerStatsMap(data.events());
        MatchProtocol protocol = data.protocol();

        String note = normalizeExportNote(data);

        return new SeasonProtocolExportMatchData(
            data.match().getId(),
            data.match().getTour().getName(),
            data.match().getKickoffAt(),
            data.match().getHomeTeam().getName(),
            data.match().getAwayTeam().getName(),
            protocol.getHomeScore(),
            protocol.getAwayScore(),
            protocol.isHomeTechnicalDefeat(),
            protocol.isAwayTechnicalDefeat(),
            note,
            List.of(
                new SeasonProtocolExportRefereeData("Главный арбитр", protocol.getChiefReferee() == null ? protocol.getChiefRefereeName() : protocol.getChiefReferee().getFullName()),
                new SeasonProtocolExportRefereeData("Помощник 1", protocol.getAssistantRefereeOne() == null ? protocol.getAssistantRefereeOneName() : protocol.getAssistantRefereeOne().getFullName()),
                new SeasonProtocolExportRefereeData("Помощник 2", protocol.getAssistantRefereeTwo() == null ? protocol.getAssistantRefereeTwoName() : protocol.getAssistantRefereeTwo().getFullName())
            ),
            List.of(
                toSeasonProtocolExportTeamData(data.homeLineup(), statsByPlayerKey),
                toSeasonProtocolExportTeamData(data.awayLineup(), statsByPlayerKey)
            ),
            buildSeasonProtocolExportFileName(data.match()),
            pdfDetails(data.match(), data.events()), ProtocolSection.of(data.match())
        );
    }

    private SeasonProtocolExportMatchData toSeasonProtocolExportMatchData(
        MatchProtocolExportSnapshot snapshot, TourMatch match, List<MatchEvent> events
    ) {
        Map<Long, Boolean> starterByPlayerId = matchLineupPlayerRepository.findAllDetailedByMatchId(snapshot.getMatchId()).stream()
            .collect(java.util.stream.Collectors.toMap(
                lineupPlayer -> lineupPlayer.getPlayer().getId(),
                MatchLineupPlayer::isStarter,
                (existing, ignored) -> existing,
                LinkedHashMap::new
            ));
        List<SeasonProtocolExportTeamData> teams = readSnapshotJson(snapshot.getTeamsJson(), EXPORT_TEAMS_TYPE);
        List<SeasonProtocolExportTeamData> teamsWithLineupRoles = teams.stream()
            .map(team -> new SeasonProtocolExportTeamData(
                team.teamName(),
                team.players().stream()
                    .map(player -> new SeasonProtocolExportPlayerData(
                        player.playerId(),
                        player.playerName(),
                        player.sortOrder(),
                        starterByPlayerId.getOrDefault(player.playerId(), player.isStarter()),
                        player.goals(),
                        player.yellowCards(),
                        player.redCards()
                    ))
                    .toList()
            ))
            .toList();

        return new SeasonProtocolExportMatchData(
            snapshot.getMatchId(),
            snapshot.getTourName(),
            snapshot.getKickoffAt(),
            snapshot.getHomeTeamName(),
            snapshot.getAwayTeamName(),
            snapshot.getHomeScore(),
            snapshot.getAwayScore(),
            snapshot.isHomeTechnicalDefeat(),
            snapshot.isAwayTechnicalDefeat(),
            snapshot.getNote(),
            readSnapshotJson(snapshot.getRefereesJson(), EXPORT_REFEREES_TYPE),
            teamsWithLineupRoles,
            buildProtocolExportFileName(
                snapshot.getKickoffAt(),
                firstNonBlank(snapshot.getHomeTeamShortName(), snapshot.getHomeTeamName()),
                firstNonBlank(snapshot.getAwayTeamShortName(), snapshot.getAwayTeamName())
            ),
            pdfDetails(match, events), ProtocolSection.of(match)
        );
    }

    // Keep stored snapshots intact. Older ones only contain aggregate goals and cards.
    private static final List<MatchEventType> PDF_EVENT_TYPES = List.of(
        MatchEventType.PENALTY_GOAL, MatchEventType.MISSED_PENALTY, MatchEventType.OWN_GOAL);

    private PdfDetails pdfDetails(TourMatch match, List<MatchEvent> events) {
        var counts = events.stream()
            .filter(e -> PDF_EVENT_TYPES.contains(e.getEventType()) && e.getPlayer() != null && e.getTeam() != null)
            .collect(java.util.stream.Collectors.groupingBy(e -> new PdfEvent(
                e.getTeam().getId().equals(match.getHomeTeam().getId()), e.getPlayer().getId(), e.getEventType()
            ), java.util.stream.Collectors.counting()));
        return new PdfDetails(match.getHomeTeam().getLogoDataUrl(), match.getAwayTeam().getLogoDataUrl(), counts);
    }

    public record PdfEvent(boolean home, Long playerId, MatchEventType type) {}
    public record PdfDetails(String homeLogo, String awayLogo, Map<PdfEvent, Long> counts) {}

    private void syncSeasonProtocolExportSnapshot(MatchDetailsData data) {
        if (data.protocol().getStatus() == MatchProtocolStatus.VERIFIED) {
            upsertSeasonProtocolExportSnapshot(data);
            return;
        }
        matchProtocolExportSnapshotRepository.deleteByMatchId(data.match().getId());
    }

    private void upsertSeasonProtocolExportSnapshot(MatchDetailsData data) {
        SeasonProtocolExportMatchData exportData = toSeasonProtocolExportMatchData(data);
        MatchProtocolExportSnapshot snapshot = matchProtocolExportSnapshotRepository.findByMatchId(data.match().getId())
            .orElseGet(MatchProtocolExportSnapshot::new);

        snapshot.setSeasonId(data.match().getTour().getSeason().getId());
        snapshot.setMatchId(data.match().getId());
        snapshot.setTourSortOrder(data.match().getTour().getSortOrder());
        snapshot.setKickoffAt(exportData.kickoffAt());
        snapshot.setTourName(exportData.tourName());
        snapshot.setHomeTeamName(exportData.homeTeamName());
        snapshot.setAwayTeamName(exportData.awayTeamName());
        snapshot.setHomeTeamShortName(firstNonBlank(data.match().getHomeTeam().getShortName(), data.match().getHomeTeam().getName()));
        snapshot.setAwayTeamShortName(firstNonBlank(data.match().getAwayTeam().getShortName(), data.match().getAwayTeam().getName()));
        snapshot.setHomeScore(exportData.homeScore());
        snapshot.setAwayScore(exportData.awayScore());
        snapshot.setHomeTechnicalDefeat(exportData.homeTechnicalDefeat());
        snapshot.setAwayTechnicalDefeat(exportData.awayTechnicalDefeat());
        snapshot.setNote(exportData.note());
        snapshot.setFileName(exportData.fileName());
        snapshot.setRefereesJson(writeSnapshotJson(exportData.referees()));
        snapshot.setTeamsJson(writeSnapshotJson(exportData.teams()));
        snapshot.setUpdatedAt(OffsetDateTime.now());
        matchProtocolExportSnapshotRepository.save(snapshot);
    }

    private String writeSnapshotJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Не удалось сохранить снимок подтвержденного протокола.", exception);
        }
    }

    private <T> T readSnapshotJson(String rawJson, TypeReference<T> typeReference) {
        try {
            return objectMapper.readValue(rawJson, typeReference);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Не удалось прочитать снимок подтвержденного протокола.", exception);
        }
    }

    private SeasonProtocolExportTeamData toSeasonProtocolExportTeamData(TeamLineupData lineup, Map<String, ProtocolPlayerStats> statsByPlayerKey) {
        return new SeasonProtocolExportTeamData(
            lineup.teamName(),
            lineup.players().stream()
                .map(player -> {
                    ProtocolPlayerStats stats = statsByPlayerKey.getOrDefault(playerStatsKey(lineup.teamId(), player.playerId()), ProtocolPlayerStats.EMPTY);
                    return new SeasonProtocolExportPlayerData(
                        player.playerId(),
                        player.playerName(),
                        player.sortOrder(),
                        player.isStarter(),
                        stats.goals(),
                        stats.yellowCards(),
                        stats.redCards()
                    );
                })
                .toList()
        );
    }

    private Map<String, ProtocolPlayerStats> buildProtocolPlayerStatsMap(List<MatchEvent> events) {
        Map<String, ProtocolPlayerStats> statsByPlayerKey = new LinkedHashMap<>();

        for (MatchEvent event : events) {
            if (event.getTeam() == null || event.getPlayer() == null) {
                continue;
            }

            String key = playerStatsKey(event.getTeam().getId(), event.getPlayer().getId());
            ProtocolPlayerStats current = statsByPlayerKey.getOrDefault(key, ProtocolPlayerStats.EMPTY);
            statsByPlayerKey.put(key, switch (event.getEventType()) {
                case GOAL, PENALTY_GOAL -> current.withGoals(current.goals() + 1);
                case YELLOW_CARD, RED_CARD, SECOND_YELLOW_RED -> current
                    .withYellowCards(current.yellowCards() + event.getEventType().cautions())
                    .withRedCards(current.redCards() + event.getEventType().dismissals());
                default -> current;
            });
        }

        return statsByPlayerKey;
    }

    private String normalizeExportNote(MatchDetailsData data) {
        MatchProtocol protocol = data.protocol();
        if (protocol.isHomeTechnicalDefeat()) {
            return "Зафиксировано техническое поражение команды " + data.match().getHomeTeam().getName() + ".";
        }
        if (protocol.isAwayTechnicalDefeat()) {
            return "Зафиксировано техническое поражение команды " + data.match().getAwayTeam().getName() + ".";
        }
        return normalizeNullable(protocol.getNotes()) == null ? "Дополнительные замечания по матчу не указаны." : normalizeNullable(protocol.getNotes());
    }

    private String buildSeasonProtocolExportFileName(TourMatch match) {
        return buildProtocolExportFileName(
            match.getKickoffAt(),
            firstNonBlank(match.getHomeTeam().getShortName(), match.getHomeTeam().getName()),
            firstNonBlank(match.getAwayTeam().getShortName(), match.getAwayTeam().getName())
        );
    }

    static String buildProtocolExportFileName(OffsetDateTime kickoffAt, String homeTeamName, String awayTeamName) {
        String date = kickoffAt == null ? "date-unknown" : kickoffAt.format(EXPORT_FILE_DATE_FORMATTER);
        String home = sanitizeFileNamePart(homeTeamName, "home");
        String away = sanitizeFileNamePart(awayTeamName, "away");
        return "protocol_" + home + "_" + away + "_" + date + ".pdf";
    }

    private static String firstNonBlank(String preferred, String fallback) {
        return preferred == null || preferred.isBlank() ? fallback : preferred;
    }

    private static String sanitizeFileNamePart(String value, String fallback) {
        String normalized = value == null ? fallback : value.trim();
        if (normalized.isEmpty()) {
            normalized = fallback;
        }
        String sanitized = normalized
            .replaceAll("[\\\\/:*?\"<>|]", "_")
            .replaceAll("\\s+", "_")
            .replaceAll("_+", "_")
            .replaceAll("^_|_$", "");
        return sanitized.isEmpty() ? fallback : sanitized;
    }

    private String playerStatsKey(Long teamId, Long playerId) {
        return teamId + ":" + playerId;
    }

    private TeamLineupData buildLineupData(
        TourMatch match,
        Team team,
        Long seasonId,
        Map<Long, MatchLineup> lineupsByTeamId,
        Map<Long, List<MatchLineupPlayer>> playersByTeamId,
        Map<Long, SeasonDisciplineService.PlayerMatchDiscipline> suspendedPlayers
    ) {
        MatchLineup lineup = lineupsByTeamId.get(team.getId());
        List<LineupPlayerData> players = playersByTeamId.getOrDefault(team.getId(), List.of()).stream()
            .map(item -> new LineupPlayerData(
                item.getPlayer().getId(),
                item.getPlayer().getFullName(),
                item.getPlayer().isGoalkeeper(),
                item.isStarter(),
                item.getSortOrder(),
                seasonId,
                suspendedPlayers.containsKey(item.getPlayer().getId()),
                suspendedPlayers.containsKey(item.getPlayer().getId()) ? suspendedPlayers.get(item.getPlayer().getId()).reason() : null
            ))
            .toList();
        Set<Long> selectedPlayerIds = players.stream()
            .map(LineupPlayerData::playerId)
            .collect(java.util.stream.Collectors.toSet());
        List<Player> eligiblePlayers = isCupMatch(match)
            ? competitionService.eligiblePlayers(seasonId, match.getTour().getCompetition().getId(), team.getId())
            : seasonPlayerService.listEligibleRosterMemberships(team.getId(), seasonId).stream().map(PlayerTeam::getPlayer).toList();
        List<AvailablePlayerData> availablePlayers = eligiblePlayers.stream()
            .filter(item -> !selectedPlayerIds.contains(item.getId()))
            .map(item -> new AvailablePlayerData(
                item.getId(),
                item.getFullName(),
                item.isGoalkeeper(),
                seasonId,
                suspendedPlayers.containsKey(item.getId()),
                suspendedPlayers.containsKey(item.getId()) ? suspendedPlayers.get(item.getId()).reason() : null
            ))
            .toList();

        return new TeamLineupData(
            match.getId(),
            team.getId(),
            team.getName(),
            lineup == null ? null : lineup.getSubmittedAt(),
            lineup == null ? null : lineup.getSubmittedByUserId(),
            players,
            availablePlayers
        );
    }

    private void syncProtocolStatusAfterLineupChange(TourMatch match, Long actorUserId) {
        MatchProtocol protocol = getOrCreateProtocol(match, actorUserId);
        if (protocol.getStatus() != MatchProtocolStatus.SCHEDULED && protocol.getStatus() != MatchProtocolStatus.LINEUPS_SUBMITTED) {
            return;
        }

        boolean homeSubmitted = matchLineupRepository.existsByMatch_IdAndTeam_Id(match.getId(), match.getHomeTeam().getId());
        boolean awaySubmitted = matchLineupRepository.existsByMatch_IdAndTeam_Id(match.getId(), match.getAwayTeam().getId());
        protocol.setStatus(homeSubmitted && awaySubmitted ? MatchProtocolStatus.LINEUPS_SUBMITTED : MatchProtocolStatus.SCHEDULED);
        protocol.setUpdatedByUserId(actorUserId);
        protocol.setUpdatedAt(OffsetDateTime.now());
        matchProtocolRepository.save(protocol);
    }

    private void invalidateResult(TourMatch match) {
        var competition = match.getTour().getCompetition();
        if (competition != null && competition.isHonorsPublished()) competition.setHonorsPublished(false);
        if (isCupMatch(match)) competitionService.invalidateCupResult(match.getId());
        else playoffs.invalidate(match);
    }

    private boolean isCupMatch(TourMatch match) {
        return match.getTour().getCompetition() != null
            && match.getTour().getCompetition().getType() == com.footballstats.backend.domain.CompetitionType.CUP;
    }

    private void validateRequiredLineupsForProtocolStatus(TourMatch match, MatchProtocolStatus status, boolean allowMissingLineups) {
        if (status != MatchProtocolStatus.FINISHED && status != MatchProtocolStatus.VERIFIED) {
            return;
        }
        if (allowMissingLineups) {
            return;
        }

        boolean homeSubmitted = matchLineupRepository.existsByMatch_IdAndTeam_Id(match.getId(), match.getHomeTeam().getId());
        boolean awaySubmitted = matchLineupRepository.existsByMatch_IdAndTeam_Id(match.getId(), match.getAwayTeam().getId());
        if (!homeSubmitted || !awaySubmitted) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Нельзя завершить или подтвердить протокол, пока не поданы обе заявки на матч."
            );
        }
    }

    private void validateTechnicalDefeat(boolean homeTechnicalDefeat, boolean awayTechnicalDefeat) {
        if (homeTechnicalDefeat && awayTechnicalDefeat) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Нельзя поставить техническое поражение обеим командам одновременно.");
        }
    }

    private ProtocolScoreData resolveProtocolScore(
        TourMatch match,
        Integer homeScore,
        Integer awayScore,
        boolean homeTechnicalDefeat,
        boolean awayTechnicalDefeat,
        List<PlayerProtocolStatDraft> playerStats,
        boolean allowManualScoreWithoutPlayerStats
    ) {
        if (homeTechnicalDefeat) {
            validateEmptyPlayerStatsForTechnicalDefeat(playerStats);
            return new ProtocolScoreData(0, 3);
        }
        if (awayTechnicalDefeat) {
            validateEmptyPlayerStatsForTechnicalDefeat(playerStats);
            return new ProtocolScoreData(3, 0);
        }

        int normalizedHomeScore = homeScore == null ? 0 : Math.max(0, homeScore);
        int normalizedAwayScore = awayScore == null ? 0 : Math.max(0, awayScore);
        if (allowManualScoreWithoutPlayerStats) {
            return new ProtocolScoreData(normalizedHomeScore, normalizedAwayScore);
        }

        long generatedHomeGoals = countGoals(match.getHomeTeam().getId(), playerStats);
        long generatedAwayGoals = countGoals(match.getAwayTeam().getId(), playerStats);

        if (generatedHomeGoals != normalizedHomeScore || generatedAwayGoals != normalizedAwayScore) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Сумма голов по игрокам должна совпадать со счетом матча."
            );
        }

        return new ProtocolScoreData(normalizedHomeScore, normalizedAwayScore);
    }

    private boolean canUseSuperAdminScoreOnlyProtocol(boolean superAdmin, List<PlayerProtocolStatDraft> playerStatDrafts) {
        if (!superAdmin) {
            return false;
        }

        List<PlayerProtocolStatDraft> source = playerStatDrafts == null ? List.of() : playerStatDrafts;
        return source.stream().noneMatch(this::hasAnyStats);
    }

    private List<PlayerProtocolStatDraft> normalizePlayerStats(TourMatch match, List<PlayerProtocolStatDraft> playerStatDrafts) {
        List<PlayerProtocolStatDraft> source = playerStatDrafts == null ? List.of() : playerStatDrafts;
        if (source.isEmpty()) {
            return List.of();
        }

        Map<Long, Set<Long>> lineupPlayerIdsByTeam = new LinkedHashMap<>();
        for (MatchLineupPlayer lineupPlayer : matchLineupPlayerRepository.findAllDetailedByMatchId(match.getId())) {
            Long teamId = lineupPlayer.getLineup().getTeam().getId();
            lineupPlayerIdsByTeam.computeIfAbsent(teamId, ignored -> new HashSet<>()).add(lineupPlayer.getPlayer().getId());
        }

        Map<String, PlayerProtocolStatDraft> uniqueStats = new LinkedHashMap<>();
        for (PlayerProtocolStatDraft draft : source) {
            if (draft == null || draft.teamId() == null || draft.playerId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Для статистики игрока обязательны teamId и playerId.");
            }

            Team team = resolveEventTeam(match, draft.teamId());
            Set<Long> lineupPlayerIds = lineupPlayerIdsByTeam.getOrDefault(team.getId(), Set.of());
            if (!lineupPlayerIds.contains(draft.playerId())) {
                throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Статистику можно заполнять только для игроков, включенных в заявку матча."
                );
            }

            String uniqueKey = team.getId() + ":" + draft.playerId();
            if (uniqueStats.containsKey(uniqueKey)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Игрок не может повторяться в протоколе дважды.");
            }

            int yellow = normalizeNonNegative(draft.yellowCards(), "Количество жёлтых карточек не может быть отрицательным.");
            int red = normalizeNonNegative(draft.redCards(), "Количество красных карточек не может быть отрицательным.");
            if (yellow > 2 || red > 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "За матч игрок может получить не более двух ЖК и одного удаления.");
            }
            if (yellow == 2 && red > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Вторая ЖК уже означает удаление. Не указывайте дополнительную прямую КК.");
            }
            if (draft.penaltyGoals() > draft.goals()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Забитых пенальти больше, чем голов игрока.");
            }
            uniqueStats.put(uniqueKey, new PlayerProtocolStatDraft(
                team.getId(),
                draft.playerId(),
                normalizeNonNegative(draft.goals(), "Количество голов не может быть отрицательным."),
                yellow,
                red,
                normalizeNonNegative(draft.penaltyGoals(), "Число забитых пенальти не может быть отрицательным."),
                normalizeNonNegative(draft.missedPenalties(), "Число промахов не может быть отрицательным."),
                normalizeNonNegative(draft.ownGoals(), "Число автоголов не может быть отрицательным.")
            ));
        }

        return uniqueStats.values().stream()
            .sorted(Comparator.comparing(PlayerProtocolStatDraft::teamId).thenComparing(PlayerProtocolStatDraft::playerId))
            .toList();
    }

    private List<MatchEventDraft> buildEventDraftsFromPlayerStats(List<PlayerProtocolStatDraft> playerStats) {
        List<MatchEventDraft> eventDrafts = new ArrayList<>();
        int sortOrder = 1;
        for (PlayerProtocolStatDraft playerStat : playerStats) {
            sortOrder = appendRepeatedEvents(eventDrafts, MatchEventType.GOAL, playerStat, playerStat.goals() - playerStat.penaltyGoals(), sortOrder);
            sortOrder = appendRepeatedEvents(eventDrafts, MatchEventType.PENALTY_GOAL, playerStat, playerStat.penaltyGoals(), sortOrder);
            sortOrder = appendRepeatedEvents(eventDrafts, MatchEventType.MISSED_PENALTY, playerStat, playerStat.missedPenalties(), sortOrder);
            sortOrder = appendRepeatedEvents(eventDrafts, MatchEventType.OWN_GOAL, playerStat, playerStat.ownGoals(), sortOrder);
            if (playerStat.yellowCards() > 0) {
                sortOrder = appendRepeatedEvents(eventDrafts, MatchEventType.YELLOW_CARD, playerStat, 1, sortOrder);
            }
            if (playerStat.yellowCards() == 2) {
                sortOrder = appendRepeatedEvents(eventDrafts, MatchEventType.SECOND_YELLOW_RED, playerStat, 1, sortOrder);
            } else if (playerStat.redCards() == 1) {
                sortOrder = appendRepeatedEvents(eventDrafts, MatchEventType.RED_CARD, playerStat, 1, sortOrder);
            }
        }
        return eventDrafts;
    }

    private int appendRepeatedEvents(
        List<MatchEventDraft> eventDrafts,
        MatchEventType eventType,
        PlayerProtocolStatDraft playerStat,
        int count,
        int sortOrderStart
    ) {
        int nextSortOrder = sortOrderStart;
        for (int index = 0; index < count; index += 1) {
            eventDrafts.add(new MatchEventDraft(
                eventType,
                playerStat.teamId(),
                playerStat.playerId(),
                null,
                0,
                null,
                null,
                nextSortOrder
            ));
            nextSortOrder += 1;
        }
        return nextSortOrder;
    }

    private void validateEmptyPlayerStatsForTechnicalDefeat(List<PlayerProtocolStatDraft> playerStats) {
        boolean hasNonZeroStats = playerStats.stream().anyMatch(this::hasAnyStats);
        if (hasNonZeroStats) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "При техническом поражении статистика игроков должна быть пустой."
            );
        }
    }

    private long countGoals(Long teamId, List<PlayerProtocolStatDraft> playerStats) {
        return playerStats.stream()
            .mapToLong(item -> teamId.equals(item.teamId()) ? item.goals() : item.ownGoals())
            .sum();
    }

    private boolean hasAnyStats(PlayerProtocolStatDraft playerStat) {
        return playerStat.goals() > 0 || playerStat.yellowCards() > 0 || playerStat.redCards() > 0
            || playerStat.penaltyGoals() > 0 || playerStat.missedPenalties() > 0 || playerStat.ownGoals() > 0;
    }

    private int normalizeNonNegative(Integer value, String message) {
        if (value == null) {
            return 0;
        }
        if (value < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return value;
    }

    private String normalizeNullable(String value) {
        String normalized = String.valueOf(value == null ? "" : value).trim();
        return normalized.isEmpty() ? null : normalized;
    }

    public record MatchDetailsData(
        TourMatch match,
        MatchProtocol protocol,
        List<MatchEvent> events,
        TeamLineupData homeLineup,
        TeamLineupData awayLineup,
        List<Referee> availableReferees
    ) {}

    public record SeasonProtocolExportMatchData(
        Long matchId,
        String tourName,
        OffsetDateTime kickoffAt,
        String homeTeamName,
        String awayTeamName,
        Integer homeScore,
        Integer awayScore,
        boolean homeTechnicalDefeat,
        boolean awayTechnicalDefeat,
        String note,
        List<SeasonProtocolExportRefereeData> referees,
        List<SeasonProtocolExportTeamData> teams,
        String fileName,
        PdfDetails pdf,
        ProtocolSection section
    ) {}

    public record SeasonProtocolExportRefereeData(
        String label,
        String name
    ) {}

    public record SeasonProtocolExportTeamData(
        String teamName,
        List<SeasonProtocolExportPlayerData> players
    ) {}

    public record SeasonProtocolExportPlayerData(
        Long playerId,
        String playerName,
        int sortOrder,
        boolean isStarter,
        int goals,
        int yellowCards,
        int redCards
    ) {}

    private record ProtocolPlayerStats(
        int goals,
        int yellowCards,
        int redCards
    ) {
        private static final ProtocolPlayerStats EMPTY = new ProtocolPlayerStats(0, 0, 0);

        private ProtocolPlayerStats withGoals(int value) {
            return new ProtocolPlayerStats(value, yellowCards, redCards);
        }

        private ProtocolPlayerStats withYellowCards(int value) {
            return new ProtocolPlayerStats(goals, value, redCards);
        }

        private ProtocolPlayerStats withRedCards(int value) {
            return new ProtocolPlayerStats(goals, yellowCards, value);
        }
    }

    public record TeamLineupData(
        Long matchId,
        Long teamId,
        String teamName,
        OffsetDateTime submittedAt,
        Long submittedByUserId,
        List<LineupPlayerData> players,
        List<AvailablePlayerData> availablePlayers
    ) {}

    public record LineupPlayerData(
        Long playerId,
        String playerName,
        boolean isGoalkeeper,
        boolean isStarter,
        int sortOrder,
        Long seasonId,
        boolean suspended,
        String suspensionReason
    ) {}

    public record AvailablePlayerData(
        Long playerId,
        String playerName,
        boolean isGoalkeeper,
        Long seasonId,
        boolean suspended,
        String suspensionReason
    ) {}

    private record MatchLineupsData(
        TeamLineupData homeLineup,
        TeamLineupData awayLineup
    ) {}

    public record MatchEventDraft(
        MatchEventType eventType,
        Long teamId,
        Long playerId,
        Long relatedPlayerId,
        int minute,
        Integer extraMinute,
        String valueText,
        Integer sortOrder
    ) {}

    public record PlayerProtocolStatDraft(
        Long teamId,
        Long playerId,
        int goals,
        int yellowCards,
        int redCards,
        int penaltyGoals,
        int missedPenalties,
        int ownGoals
    ) {
        public PlayerProtocolStatDraft(Long teamId, Long playerId, int goals, int yellowCards, int redCards) {
            this(teamId, playerId, goals, yellowCards, redCards, 0, 0, 0);
        }
    }

    private record ProtocolScoreData(
        int homeScore,
        int awayScore
    ) {}

    private record RefereeAssignments(
        Referee chiefReferee,
        Referee assistantRefereeOne,
        Referee assistantRefereeTwo
    ) {}
}
