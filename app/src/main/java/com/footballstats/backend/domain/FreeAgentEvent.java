package com.footballstats.backend.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "w_free_agent_event", schema = "work")
public class FreeAgentEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "season_id", nullable = false) private Long seasonId;
    @Column(name = "player_id", nullable = false) private Long playerId;
    @Column(name = "team_id", nullable = false) private Long teamId;
    @Column(nullable = false) private boolean released;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "actor_user_id") private Long actorUserId;

    protected FreeAgentEvent() {}

    public FreeAgentEvent(Long seasonId, Long playerId, Long teamId, boolean released, Long actorUserId) {
        this.seasonId = seasonId;
        this.playerId = playerId;
        this.teamId = teamId;
        this.released = released;
        this.actorUserId = actorUserId;
        this.createdAt = OffsetDateTime.now();
    }

    public boolean isReleased() { return released; }
}
