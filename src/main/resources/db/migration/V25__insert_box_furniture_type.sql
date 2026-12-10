-- 박스는 기록에 쓰고 방에는 배치하지 않는다. 이미 있는 박스도 비활성 상태와 빈 배치로 맞춘다.
INSERT INTO furniture_type (code, name, display_order, status, created_at, updated_at)
SELECT 'box', '박스', COALESCE(MAX(existing.display_order), 0) + 1, 'INACTIVE', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM furniture_type existing
ON DUPLICATE KEY UPDATE name         = '박스',
                        status       = 'INACTIVE',
                        position_x   = NULL,
                        position_y   = NULL,
                        position_z   = NULL,
                        rotation_x   = NULL,
                        rotation_y   = NULL,
                        rotation_z   = NULL,
                        rotation_w   = NULL,
                        scale_x      = NULL,
                        scale_y      = NULL,
                        scale_z      = NULL,
                        render_order = NULL;
