ALTER TABLE item
    MODIFY COLUMN image_key VARCHAR(500) NULL,
    ADD COLUMN link_url VARCHAR(500) NULL,
    ADD COLUMN link_title VARCHAR(200) NULL,
    ADD COLUMN link_thumbnail_url VARCHAR(500) NULL;

-- TV 배치는 디자인 좌표가 정해질 때 활성화한다.
INSERT INTO furniture_type (code, name, display_order, status, created_at, updated_at)
SELECT 'tv', 'TV', COALESCE(MAX(existing.display_order), 0) + 1, 'INACTIVE', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM furniture_type existing
ON DUPLICATE KEY UPDATE name         = 'TV',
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
