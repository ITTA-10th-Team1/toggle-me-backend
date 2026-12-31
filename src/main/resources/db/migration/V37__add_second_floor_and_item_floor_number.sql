ALTER TABLE item ADD COLUMN floor_number INT NOT NULL DEFAULT 1;

INSERT INTO room_floor (room_id, wall_style_id, floor_style_id, floor_number, name, created_at, updated_at)
SELECT first_floor.room_id, first_floor.wall_style_id, first_floor.floor_style_id, 2, '2층',
       UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM room_floor first_floor
WHERE first_floor.floor_number = 1
  AND NOT EXISTS (
      SELECT 1 FROM room_floor second_floor
      WHERE second_floor.room_id = first_floor.room_id AND second_floor.floor_number = 2
  );
