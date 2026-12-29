ALTER TABLE work.w_match_protocol
    ADD COLUMN chief_referee_name VARCHAR(150),
    ADD CONSTRAINT ck_chief_referee_source CHECK (chief_referee_name IS NULL OR
        (chief_referee_id IS NULL AND length(trim(chief_referee_name)) > 0));
COMMENT ON COLUMN work.w_match_protocol.chief_referee_name IS 'ФИО главного судьи только для этого матча, если судья не выбран из списка сезона';

ALTER TABLE work.w_match_protocol
    ADD COLUMN assistant_referee_one_name VARCHAR(150),
    ADD CONSTRAINT ck_assistant_referee_one_source CHECK (assistant_referee_one_name IS NULL OR
        (assistant_referee_one_id IS NULL AND length(trim(assistant_referee_one_name)) > 0));
COMMENT ON COLUMN work.w_match_protocol.assistant_referee_one_name IS 'ФИО первого помощника только для этого матча, если судья не выбран из списка сезона';

ALTER TABLE work.w_match_protocol
    ADD COLUMN assistant_referee_two_name VARCHAR(150),
    ADD CONSTRAINT ck_assistant_referee_two_source CHECK (assistant_referee_two_name IS NULL OR
        (assistant_referee_two_id IS NULL AND length(trim(assistant_referee_two_name)) > 0));
COMMENT ON COLUMN work.w_match_protocol.assistant_referee_two_name IS 'ФИО второго помощника только для этого матча, если судья не выбран из списка сезона';
