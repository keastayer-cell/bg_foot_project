package com.footballstats.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "w_season", schema = "work")
public class Season {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String name;

    @Column(name = "rounds_count", nullable = false)
    private int roundsCount = 1;

    @Column(name = "playoff_enabled", nullable = false)
    private boolean playoffEnabled = false;

    @Column(name = "playoff_team_count")
    private Integer playoffTeamCount;

    @Column(name = "application_deadline")
    private LocalDate applicationDeadline;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeasonStatus status = SeasonStatus.DRAFT;

    @Column(name = "max_roster_size")
    private Integer maxRosterSize;

    @Column(name = "players_on_field", nullable = false)
    private int playersOnField = 11;

    @Column(name = "transfer_window_start_date")
    private LocalDate transferWindowStartDate;

    @Column(name = "transfer_window_end_date")
    private LocalDate transferWindowEndDate;

    @Column(name = "regulation_media_id")
    private Long regulationMediaId;

    @Column(name = "regulation_updated_at")
    private OffsetDateTime regulationUpdatedAt;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    @Column(name = "updated_by_user_id")
    private Long updatedByUserId;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getCreatedByUserId() {
        return createdByUserId;
    }

    public Long getRegulationMediaId() {
        return regulationMediaId;
    }

    public void setRegulationMediaId(Long regulationMediaId) {
        this.regulationMediaId = regulationMediaId;
    }

    public OffsetDateTime getRegulationUpdatedAt() {
        return regulationUpdatedAt;
    }

    public void setRegulationUpdatedAt(OffsetDateTime regulationUpdatedAt) {
        this.regulationUpdatedAt = regulationUpdatedAt;
    }

    public int getRoundsCount() {
        return roundsCount;
    }

    public void setRoundsCount(int roundsCount) {
        this.roundsCount = roundsCount;
    }

    public boolean isPlayoffEnabled() {
        return playoffEnabled;
    }

    public void setPlayoffEnabled(boolean playoffEnabled) {
        this.playoffEnabled = playoffEnabled;
    }

    public Integer getPlayoffTeamCount() {
        return playoffTeamCount;
    }

    public void setPlayoffTeamCount(Integer playoffTeamCount) {
        this.playoffTeamCount = playoffTeamCount;
    }

    public LocalDate getApplicationDeadline() {
        return applicationDeadline;
    }

    public void setApplicationDeadline(LocalDate applicationDeadline) {
        this.applicationDeadline = applicationDeadline;
    }

    public SeasonStatus getStatus() {
        return status;
    }

    public void requireEditable() {
        if (!active) throw new IllegalArgumentException("Сезон деактивирован.");
        if (status == SeasonStatus.CLOSED) throw new IllegalArgumentException("Сезон закрыт. Архив доступен только для чтения.");
    }

    public void setStatus(SeasonStatus status) {
        this.status = status;
    }

    public Integer getMaxRosterSize() {
        return maxRosterSize;
    }

    public void setMaxRosterSize(Integer maxRosterSize) {
        this.maxRosterSize = maxRosterSize;
    }

    public int getPlayersOnField() {
        return playersOnField;
    }

    public void setPlayersOnField(int playersOnField) {
        this.playersOnField = playersOnField;
    }

    public LocalDate getTransferWindowStartDate() {
        return transferWindowStartDate;
    }

    public void setTransferWindowStartDate(LocalDate transferWindowStartDate) {
        this.transferWindowStartDate = transferWindowStartDate;
    }

    public LocalDate getTransferWindowEndDate() {
        return transferWindowEndDate;
    }

    public void setTransferWindowEndDate(LocalDate transferWindowEndDate) {
        this.transferWindowEndDate = transferWindowEndDate;
    }

    public void setCreatedByUserId(Long createdByUserId) {
        this.createdByUserId = createdByUserId;
    }

    public Long getUpdatedByUserId() {
        return updatedByUserId;
    }

    public void setUpdatedByUserId(Long updatedByUserId) {
        this.updatedByUserId = updatedByUserId;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
