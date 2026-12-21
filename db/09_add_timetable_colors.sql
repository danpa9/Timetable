-- Existing selections receive their first color when their workspace is loaded.
USE jsp_timetable;

SET @item_color_migration = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE timetable_item ADD COLUMN color_index TINYINT UNSIGNED NULL CHECK (color_index BETWEEN 1 AND 10)',
        'DO 0')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timetable_item' AND COLUMN_NAME = 'color_index'
);
PREPARE add_item_color FROM @item_color_migration;
EXECUTE add_item_color;
DEALLOCATE PREPARE add_item_color;

SET @event_color_migration = (
    SELECT IF(COUNT(*) = 0,
        'ALTER TABLE timetable_event ADD COLUMN color_index TINYINT UNSIGNED NULL CHECK (color_index BETWEEN 1 AND 10)',
        'DO 0')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'timetable_event' AND COLUMN_NAME = 'color_index'
);
PREPARE add_event_color FROM @event_color_migration;
EXECUTE add_event_color;
DEALLOCATE PREPARE add_event_color;
