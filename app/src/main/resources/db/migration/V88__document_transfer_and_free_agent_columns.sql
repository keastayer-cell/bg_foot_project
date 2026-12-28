COMMENT ON TABLE work.w_free_agent_event IS 'История отзаявок и дозаявок свободных агентов в рамках сезона';
COMMENT ON COLUMN work.w_free_agent_event.id IS 'Идентификатор события свободного агента';
COMMENT ON COLUMN work.w_free_agent_event.season_id IS 'Сезон, в котором произошло событие';
COMMENT ON COLUMN work.w_free_agent_event.player_id IS 'Игрок, к которому относится событие';
COMMENT ON COLUMN work.w_free_agent_event.team_id IS 'Команда, из которой отзаявлен или в которую дозаявлен игрок';
COMMENT ON COLUMN work.w_free_agent_event.released IS 'Признак отзаявки в свободные агенты (true — отзаявка, false — дозаявка)';
COMMENT ON COLUMN work.w_free_agent_event.created_at IS 'Дата и время фиксации события';
COMMENT ON COLUMN work.w_free_agent_event.actor_user_id IS 'Пользователь, зафиксировавший событие';

COMMENT ON COLUMN work.w_season_application.supplemental IS 'Признак дозаявки игрока в ходе сезона';
COMMENT ON COLUMN work.w_season_transfer_request.approved_at IS 'Дата и время одобрения заявки на трансфер';
