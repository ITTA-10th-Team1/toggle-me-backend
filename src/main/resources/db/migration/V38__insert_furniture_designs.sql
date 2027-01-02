-- 책상의 서버 코드는 bookshelf다. 종류별로 id가 가장 작은 디자인이 기본이라 기존 기본 디자인을 유지한다.
-- 같은 종류에 같은 노드 이름이 있으면 그 디자인만 건너뛴다.
INSERT INTO furniture_variant (furniture_type_id, name, asset_object_key, object_node_name,
                               width_units, height_units, status, created_at, updated_at)
SELECT type.id, seed.name, 'assets/models/toggleme_room.glb', seed.node, 1, 1, 'ACTIVE',
       UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM (SELECT 1 AS seq, 'mirror' AS code, '모카 거울' AS name, 'mirror_mocha' AS node
      UNION ALL
      SELECT 2, 'mirror', '월넛 거울', 'mirror_walnut'
      UNION ALL
      SELECT 3, 'fridge', '민트 냉장고', 'fridge_mint'
      UNION ALL
      SELECT 4, 'fridge', '세이지 냉장고', 'fridge_sage'
      UNION ALL
      SELECT 5, 'bookshelf', '체리 책상', 'desk_cherry'
      UNION ALL
      SELECT 6, 'bookshelf', '우드 책상', 'desk_wood'
      UNION ALL
      SELECT 7, 'vanity', '미스티 화장대', 'vanity_misty'
      UNION ALL
      SELECT 8, 'vanity', '월넛 화장대', 'vanity_walnut'
      UNION ALL
      SELECT 9, 'tv', '써니 TV', 'tv_sunny'
      UNION ALL
      SELECT 10, 'tv', '월넛 TV', 'tv_walnut') seed
    JOIN furniture_type type ON type.code = seed.code
    LEFT JOIN furniture_variant variant ON variant.furniture_type_id = type.id
        AND variant.object_node_name = seed.node
WHERE variant.id IS NULL
ORDER BY seed.seq;
