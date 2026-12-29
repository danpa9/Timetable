-- Every visit counts, with or without an account. A visit is one browser session.
USE jsp_timetable;

CREATE TABLE IF NOT EXISTS visit_total (
    total_id TINYINT NOT NULL,
    visits BIGINT NOT NULL,
    PRIMARY KEY (total_id)
) ENGINE=InnoDB;

INSERT IGNORE INTO visit_total(total_id,visits) VALUES(1,0);
