-- Never choose an archive winner silently if a legacy database has several active seasons.
CREATE UNIQUE INDEX uq_w_season_one_active ON work.w_season (status)
    WHERE active AND status = 'ACTIVE';
COMMENT ON INDEX work.uq_w_season_one_active IS 'Одновременно доступен только один сезон со статусом ACTIVE';
