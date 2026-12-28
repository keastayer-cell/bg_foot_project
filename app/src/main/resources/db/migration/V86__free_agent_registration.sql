ALTER TABLE work.w_season_application ADD COLUMN supplemental boolean NOT NULL DEFAULT false;

-- A release pauses the player's ban until their next approved registration.
CREATE TABLE work.w_free_agent_event (
    id bigserial PRIMARY KEY,
    season_id bigint NOT NULL REFERENCES work.w_season(id),
    player_id bigint NOT NULL REFERENCES work.w_player(id),
    team_id bigint NOT NULL REFERENCES work.w_team(id),
    released boolean NOT NULL,
    created_at timestamptz NOT NULL,
    actor_user_id bigint
);
CREATE INDEX ix_free_agent_history ON work.w_free_agent_event (season_id, player_id, id);
