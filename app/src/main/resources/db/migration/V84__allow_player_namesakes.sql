ALTER TABLE work.w_player DROP CONSTRAINT IF EXISTS w_player_full_name_key;
CREATE INDEX IF NOT EXISTS ix_w_player_full_name_lower ON work.w_player (lower(full_name));
