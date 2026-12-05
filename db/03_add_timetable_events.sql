USE jsp_timetable;

CREATE TABLE IF NOT EXISTS timetable_event (
    timetable_id BIGINT NOT NULL,
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(120) NOT NULL,
    classroom VARCHAR(120),
    professor VARCHAR(80),
    credits DECIMAL(4,1) NOT NULL DEFAULT 0,
    PRIMARY KEY (timetable_id, event_id),
    CONSTRAINT fk_timetable_event_timetable FOREIGN KEY (timetable_id)
        REFERENCES timetable (timetable_id) ON DELETE CASCADE,
    CONSTRAINT ck_timetable_event_credits CHECK (credits >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS timetable_event_time (
    timetable_id BIGINT NOT NULL,
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    weekday SMALLINT NOT NULL,
    start_period SMALLINT NOT NULL,
    end_period SMALLINT NOT NULL,
    PRIMARY KEY (timetable_id, event_id, weekday, start_period),
    CONSTRAINT fk_timetable_event_time_event FOREIGN KEY (timetable_id, event_id)
        REFERENCES timetable_event (timetable_id, event_id) ON DELETE CASCADE,
    CONSTRAINT ck_timetable_event_time_weekday CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT ck_timetable_event_time_periods CHECK (start_period BETWEEN 1 AND 20 AND end_period BETWEEN start_period AND 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
