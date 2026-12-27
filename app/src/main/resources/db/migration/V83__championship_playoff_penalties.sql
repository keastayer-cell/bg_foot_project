ALTER TABLE work.w_season_playoff_tie
    ADD COLUMN home_penalty_score INTEGER CHECK (home_penalty_score >= 0),
    ADD COLUMN away_penalty_score INTEGER CHECK (away_penalty_score >= 0);
COMMENT ON COLUMN work.w_season_playoff_tie.home_penalty_score IS 'Голы первой команды пары в серии пенальти';
COMMENT ON COLUMN work.w_season_playoff_tie.away_penalty_score IS 'Голы второй команды пары в серии пенальти';

INSERT INTO work.w_api_access_rule(role_id, url_pattern, http_method, active)
SELECT id, '/api/seasons/*/playoff/ties/*/winner', 'POST', TRUE
FROM work.w_role WHERE code IN ('SUPER_ADMIN', 'REFEREE')
ON CONFLICT DO NOTHING;
