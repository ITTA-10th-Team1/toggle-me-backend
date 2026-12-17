-- 화장대는 카탈로그 끝에 추가한다. 이미 있으면 기존 표시 순서를 유지한다.
INSERT INTO furniture_type (code, name, display_order, status, created_at, updated_at)
SELECT 'vanity', '화장대', COALESCE(MAX(existing.display_order), 0) + 1, 'ACTIVE',
       UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM furniture_type existing
ON DUPLICATE KEY UPDATE name = '화장대';

-- 12/15 방 GLB 좌표. 프론트의 desk 노드는 기존 bookshelf 타입이다.
UPDATE furniture_type type
    JOIN (SELECT 'mirror' AS code,
                 -1.8110523223876953 AS position_x, 0.37093812227249146 AS position_y,
                 1.90090811252594 AS position_z,
                 0.5865176916122437 AS rotation_x, 0.39496469497680664 AS rotation_y,
                 -0.5865176320075989 AS rotation_z, 0.39496466517448425 AS rotation_w,
                 0.7823610901832581 AS scale_x, 0.7823609709739685 AS scale_y,
                 0.7823609709739685 AS scale_z, 1 AS render_order
          UNION ALL
          SELECT 'fridge',
                 -0.21434009075164795, 1.145998239517212, -1.5000200271606445,
                 0, -0.7071061730384827, 0, 0.707107424736023,
                 0.7806870937347412, 0.7806870937347412, 0.7806870937347412, 2
          UNION ALL
          SELECT 'bookshelf',
                 -1.56668221950531, 0.3817214369773865, 0.5421517491340637,
                 0, 0, 0, 1, 1, 1, 1, 3
          UNION ALL
          SELECT 'vanity',
                 -1.5911041498184204, 0.3847663998603821, -1.1140766143798828,
                 0, 0, 0, 1, 1, 1, 1, 4
          UNION ALL
          SELECT 'tv',
                 1.075451135635376, 0.4235686659812927, -1.5384706258773804,
                 0, 0, 0, 1, 1, 1, 1, 5) seed ON seed.code = type.code
SET type.position_x   = seed.position_x,
    type.position_y   = seed.position_y,
    type.position_z   = seed.position_z,
    type.rotation_x   = seed.rotation_x,
    type.rotation_y   = seed.rotation_y,
    type.rotation_z   = seed.rotation_z,
    type.rotation_w   = seed.rotation_w,
    type.scale_x      = seed.scale_x,
    type.scale_y      = seed.scale_y,
    type.scale_z      = seed.scale_z,
    type.render_order = seed.render_order,
    type.status       = CASE WHEN type.code IN ('vanity', 'tv') THEN 'ACTIVE' ELSE type.status END,
    type.updated_at   = UTC_TIMESTAMP(6);

INSERT INTO furniture_variant (furniture_type_id, name, asset_object_key, object_node_name,
                               width_units, height_units, status, created_at, updated_at)
SELECT type.id, seed.name, 'assets/models/toggleme_room.glb', type.code, 1, 1, 'ACTIVE',
       UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM (SELECT 'vanity' AS code, '기본 화장대' AS name
      UNION ALL
      SELECT 'tv', '기본 TV') seed
    JOIN furniture_type type ON type.code = seed.code
WHERE NOT EXISTS (SELECT 1
                  FROM furniture_variant variant
                  WHERE variant.furniture_type_id = type.id AND variant.status = 'ACTIVE');

-- V17 위치·회전, V19 배율, V24 책장 배치와 모두 일치하는 행만 갱신한다.
UPDATE room_furniture furniture
    JOIN furniture_variant variant ON variant.id = furniture.variant_id
    JOIN furniture_type type ON type.id = variant.furniture_type_id
    JOIN (SELECT 'mirror' AS code,
                 -1.3948961734771728 AS position_x, 0.38799723982810974 AS position_y,
                 1.667795181274414 AS position_z,
                 0.5865176320075989 AS rotation_x, 0.39496466517448425 AS rotation_y,
                 -0.5865176320075989 AS rotation_z, 0.39496463537216187 AS rotation_w, 1 AS render_order
          UNION ALL
          SELECT 'fridge',
                 1.1741273403167725, 1.186818853020668, -1.438000932456924,
                 0, -0.7071065902709961, 0, 0.7071069478988647, 2
          UNION ALL
          SELECT 'bookshelf',
                 -1.0408016920089722, 0.385222852230072, -0.021670036017894745,
                 0, 0, 0, 1, 3) old_default ON old_default.code = type.code
SET furniture.position_x   = type.position_x,
    furniture.position_y   = type.position_y,
    furniture.position_z   = type.position_z,
    furniture.rotation_x   = type.rotation_x,
    furniture.rotation_y   = type.rotation_y,
    furniture.rotation_z   = type.rotation_z,
    furniture.rotation_w   = type.rotation_w,
    furniture.scale_x      = type.scale_x,
    furniture.scale_y      = type.scale_y,
    furniture.scale_z      = type.scale_z,
    furniture.render_order = type.render_order,
    furniture.updated_at   = UTC_TIMESTAMP(6)
WHERE ABS(furniture.position_x - old_default.position_x) < 0.000001
  AND ABS(furniture.position_y - old_default.position_y) < 0.000001
  AND ABS(furniture.position_z - old_default.position_z) < 0.000001
  AND ABS(furniture.rotation_x - old_default.rotation_x) < 0.000001
  AND ABS(furniture.rotation_y - old_default.rotation_y) < 0.000001
  AND ABS(furniture.rotation_z - old_default.rotation_z) < 0.000001
  AND ABS(furniture.rotation_w - old_default.rotation_w) < 0.000001
  AND ABS(furniture.scale_x - 1) < 0.000001
  AND ABS(furniture.scale_y - 1) < 0.000001
  AND ABS(furniture.scale_z - 1) < 0.000001
  AND furniture.render_order = old_default.render_order;

-- 온보딩과 같은 첫 활성 디자인으로 1층에 없는 종류만 배치한다. 숨긴 가구도 이미 놓인 것으로 본다.
INSERT INTO room_furniture (floor_id, variant_id, position_x, position_y, position_z,
                            rotation_x, rotation_y, rotation_z, rotation_w,
                            scale_x, scale_y, scale_z, render_order, active, created_at, updated_at)
SELECT floor.id, variant.id, type.position_x, type.position_y, type.position_z,
       type.rotation_x, type.rotation_y, type.rotation_z, type.rotation_w,
       type.scale_x, type.scale_y, type.scale_z, type.render_order, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM room_floor floor
    CROSS JOIN furniture_type type
    JOIN furniture_variant variant ON variant.id = (SELECT MIN(candidate.id)
                                                      FROM furniture_variant candidate
                                                      WHERE candidate.furniture_type_id = type.id
                                                        AND candidate.status = 'ACTIVE')
WHERE floor.floor_number = 1
  AND type.code IN ('vanity', 'tv')
  AND NOT EXISTS (SELECT 1
                  FROM room_furniture existing
                      JOIN furniture_variant existing_variant ON existing_variant.id = existing.variant_id
                  WHERE existing.floor_id = floor.id AND existing_variant.furniture_type_id = type.id);
