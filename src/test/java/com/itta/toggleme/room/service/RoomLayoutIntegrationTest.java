package com.itta.toggleme.room.service;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.room.domain.CatalogStatus;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.domain.FurnitureVariant;
import com.itta.toggleme.room.domain.Placement;
import com.itta.toggleme.room.domain.RoomFloor;
import com.itta.toggleme.room.domain.RoomFurniture;
import com.itta.toggleme.room.domain.RoomVisibility;
import com.itta.toggleme.room.dto.FurnitureVariantResponse;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.repository.FurnitureVariantRepository;
import com.itta.toggleme.room.repository.RoomFloorRepository;
import com.itta.toggleme.room.repository.RoomFurnitureRepository;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class RoomLayoutIntegrationTest {

    private static final String V30 = "V30__activate_tv_vanity_and_update_room_layout.sql";
    private static final String V38 = "V38__insert_furniture_designs.sql";
    private static final Placement VANITY_PLACEMENT =
            Placement.at(-1.5911041498184204, 0.3847663998603821, -1.1140766143798828);
    private static final Placement TV_PLACEMENT =
            Placement.at(1.075451135635376, 0.4235686659812927, -1.5384706258773804);
    private static final Placement OLD_MIRROR_PLACEMENT = new Placement(
            -1.3948961734771728, 0.38799723982810974, 1.667795181274414,
            0.5865176320075989, 0.39496466517448425, -0.5865176320075989, 0.39496463537216187,
            1.0, 1.0, 1.0);
    private static final Placement NEW_MIRROR_PLACEMENT = new Placement(
            -1.8110523223876953, 0.37093812227249146, 1.90090811252594,
            0.5865176916122437, 0.39496469497680664, -0.5865176320075989, 0.39496466517448425,
            0.7823610901832581, 0.7823609709739685, 0.7823609709739685);

    @Autowired
    private RoomService roomService;

    @Autowired
    private FurnitureTypeService furnitureTypeService;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private RoomFloorRepository roomFloorRepository;

    @Autowired
    private RoomFurnitureRepository roomFurnitureRepository;

    @Autowired
    private FurnitureTypeRepository furnitureTypeRepository;

    @Autowired
    private FurnitureVariantRepository furnitureVariantRepository;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private EntityManager entityManager;

    @Test
    void 온보딩_방에_화장대와_TV를_새_배치로_놓는다() {
        Long roomId = roomService.createRoomWithAllFurniture(saveMember());
        Long floorId = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId).getFirst().getId();
        entityManager.flush();
        entityManager.clear();

        assertThat(roomFurnitureRepository.findAllByFloorId(floorId))
                .filteredOn(furniture -> List.of("vanity", FurnitureType.TV_CODE)
                        .contains(furniture.getVariant().getFurnitureType().getCode()))
                .extracting(furniture -> furniture.getVariant().getFurnitureType().getCode(),
                        furniture -> furniture.getVariant().getObjectNodeName(),
                        RoomFurniture::getPlacement, RoomFurniture::getRenderOrder, RoomFurniture::isActive)
                .containsExactlyInAnyOrder(
                        tuple("vanity", "vanity", VANITY_PLACEMENT, 4, true),
                        tuple(FurnitureType.TV_CODE, "tv", TV_PLACEMENT, 5, true));
    }

    @Test
    void 배치_마이그레이션은_옛_기본값만_갱신하고_숨김과_변경한_좌표를_유지한다() {
        FurnitureVariant mirror = defaultVariant("mirror");
        RoomFurniture hiddenMirror = RoomFurniture.place(createEmptyFirstFloor(), mirror, OLD_MIRROR_PLACEMENT, 1);
        hiddenMirror.customize(mirror, true);
        Long hiddenMirrorId = roomFurnitureRepository.save(hiddenMirror).getId();
        Placement movedPlacement = new Placement(
                -2.0, OLD_MIRROR_PLACEMENT.positionY(), OLD_MIRROR_PLACEMENT.positionZ(),
                OLD_MIRROR_PLACEMENT.rotationX(), OLD_MIRROR_PLACEMENT.rotationY(),
                OLD_MIRROR_PLACEMENT.rotationZ(), OLD_MIRROR_PLACEMENT.rotationW(), 1.0, 1.0, 1.0);
        Long movedMirrorId = roomFurnitureRepository.save(
                RoomFurniture.place(createEmptyFirstFloor(), mirror, movedPlacement, 1)).getId();

        runMigration(V30);

        assertThat(roomFurnitureRepository.findById(hiddenMirrorId).orElseThrow())
                .extracting(RoomFurniture::getPlacement, RoomFurniture::getRenderOrder, RoomFurniture::isActive)
                .containsExactly(NEW_MIRROR_PLACEMENT, 1, false);
        assertThat(roomFurnitureRepository.findById(movedMirrorId).orElseThrow())
                .extracting(RoomFurniture::getPlacement, RoomFurniture::getRenderOrder, RoomFurniture::isActive)
                .containsExactly(movedPlacement, 1, true);
    }

    @Test
    void 빈_1층에만_화장대와_TV를_채우고_다시_실행해도_기존_가구를_유지한다() {
        RoomFloor firstFloor = createEmptyFirstFloor();
        Long firstFloorId = firstFloor.getId();
        Long secondFloorId = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(firstFloor.getRoom().getId())
                .getLast().getId();
        RoomFloor floorWithTv = createEmptyFirstFloor();
        Long floorWithTvId = floorWithTv.getId();
        FurnitureVariant tv = defaultVariant(FurnitureType.TV_CODE);
        Placement customTvPlacement = Placement.at(2, 0, 0);
        RoomFurniture hiddenTv = RoomFurniture.place(floorWithTv, tv, customTvPlacement, 9);
        hiddenTv.customize(tv, true);
        Long hiddenTvId = roomFurnitureRepository.save(hiddenTv).getId();

        runMigration(V30);

        List<RoomFurniture> added = roomFurnitureRepository.findAllByFloorId(firstFloorId);
        assertThat(added)
                .extracting(furniture -> furniture.getVariant().getFurnitureType().getCode(),
                        RoomFurniture::getPlacement, RoomFurniture::getRenderOrder, RoomFurniture::isActive)
                .containsExactlyInAnyOrder(
                        tuple("vanity", VANITY_PLACEMENT, 4, true),
                        tuple(FurnitureType.TV_CODE, TV_PLACEMENT, 5, true));
        assertThat(roomFurnitureRepository.findAllByFloorId(secondFloorId)).isEmpty();
        assertThat(roomFurnitureRepository.findAllByFloorId(floorWithTvId))
                .extracting(furniture -> furniture.getVariant().getFurnitureType().getCode(),
                        RoomFurniture::getPlacement, RoomFurniture::getRenderOrder, RoomFurniture::isActive)
                .containsExactlyInAnyOrder(
                        tuple("vanity", VANITY_PLACEMENT, 4, true),
                        tuple(FurnitureType.TV_CODE, customTvPlacement, 9, false));

        runMigration(V30);

        assertThat(roomFurnitureRepository.findAllByFloorId(firstFloorId))
                .extracting(RoomFurniture::getId)
                .containsExactlyInAnyOrderElementsOf(added.stream().map(RoomFurniture::getId).toList());
        assertThat(roomFurnitureRepository.findAllByFloorId(floorWithTvId))
                .extracting(RoomFurniture::getId)
                .hasSize(2)
                .contains(hiddenTvId);
    }

    @Test
    void 디자인_목록은_기본_디자인_다음에_새_디자인_2종을_정해진_순서로_준다() {
        String asset = "assets/models/toggleme_room.glb";
        assertVariants("mirror",
                tuple("기본 거울", "stand", asset, 1, 1),
                tuple("모카 거울", "mirror_mocha", asset, 1, 1),
                tuple("월넛 거울", "mirror_walnut", asset, 1, 1));
        assertVariants("fridge",
                tuple("기본 냉장고", "body", asset, 1, 1),
                tuple("민트 냉장고", "fridge_mint", asset, 1, 1),
                tuple("세이지 냉장고", "fridge_sage", asset, 1, 1));
        assertVariants("bookshelf",
                tuple("기본 책장", "desk", asset, 1, 1),
                tuple("체리 책상", "desk_cherry", asset, 1, 1),
                tuple("우드 책상", "desk_wood", asset, 1, 1));
        assertVariants("vanity",
                tuple("기본 화장대", "vanity", asset, 1, 1),
                tuple("미스티 화장대", "vanity_misty", asset, 1, 1),
                tuple("월넛 화장대", "vanity_walnut", asset, 1, 1));
        assertVariants("tv",
                tuple("기본 TV", "tv", asset, 1, 1),
                tuple("써니 TV", "tv_sunny", asset, 1, 1),
                tuple("월넛 TV", "tv_walnut", asset, 1, 1));
    }

    @Test
    void 디자인_마이그레이션은_다시_실행해도_늘지_않고_빠진_디자인만_채운다() {
        List<Long> ids = furnitureVariantRepository.findAll().stream().map(FurnitureVariant::getId).toList();
        // 꺼 둔 디자인도 다시 등록하지 않는다
        assertThat(entityManager.createNativeQuery(
                "update furniture_variant set status = 'INACTIVE' where object_node_name = 'mirror_mocha'")
                .executeUpdate()).isOne();

        runMigration(V38);

        assertThat(furnitureVariantRepository.findAll()).extracting(FurnitureVariant::getId)
                .containsExactlyInAnyOrderElementsOf(ids);

        FurnitureVariant walnut = furnitureVariantRepository.findAll().stream()
                .filter(variant -> "mirror".equals(variant.getFurnitureType().getCode()))
                .filter(variant -> "mirror_walnut".equals(variant.getObjectNodeName()))
                .findFirst().orElseThrow();
        furnitureVariantRepository.delete(walnut);
        runMigration(V38);

        List<FurnitureVariant> restored = furnitureVariantRepository.findAll();
        assertThat(restored).hasSize(ids.size()).extracting(FurnitureVariant::getId)
                .containsAll(ids.stream().filter(id -> !id.equals(walnut.getId())).toList())
                .doesNotContain(walnut.getId());
        assertThat(restored).filteredOn(variant -> !ids.contains(variant.getId()))
                .extracting(variant -> variant.getFurnitureType().getCode(), FurnitureVariant::getObjectNodeName)
                .containsExactly(tuple("mirror", "mirror_walnut"));
    }

    @Test
    void 복층_마이그레이션은_기존_방에_2층을_한_번만_만들고_기존_기록은_1층으로_둔다() throws Exception {
        String[] statements = new ClassPathResource("db/migration/V37__add_second_floor_and_item_floor_number.sql")
                .getContentAsString(UTF_8).split(";", 2);
        // MySQL DDL은 별도 커넥션의 임시 테이블에 실행해 방 테스트의 롤백을 보존한다.
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create temporary table item (id bigint primary key)");
            try {
                statement.executeUpdate("insert into item (id) values (1)");
                ScriptUtils.executeSqlScript(connection, new ByteArrayResource(statements[0].getBytes(UTF_8)));
                statement.executeUpdate("insert into item (id) values (2)");
                try (ResultSet rows = statement.executeQuery("select count(*) from item where floor_number = 1")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getInt(1)).isEqualTo(2);
                }
            } finally {
                statement.execute("drop temporary table item");
            }
        }

        RoomFloor firstFloor = createEmptyFirstFloor();
        Long roomId = firstFloor.getRoom().getId();
        roomFloorRepository.delete(roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId).getLast());
        entityManager.flush();
        ResourceDatabasePopulator insertFloors =
                new ResourceDatabasePopulator(new ByteArrayResource(statements[1].getBytes(UTF_8)));

        insertFloors.execute(dataSource);
        List<RoomFloor> floors = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId);
        assertThat(floors).extracting(RoomFloor::getFloorNumber, RoomFloor::getName)
                .containsExactly(tuple(1, "1층"), tuple(2, "2층"));
        RoomFloor secondFloor = floors.getLast();
        assertThat(secondFloor.getWallStyle().getId()).isEqualTo(firstFloor.getWallStyle().getId());
        assertThat(secondFloor.getFloorStyle().getId()).isEqualTo(firstFloor.getFloorStyle().getId());
        assertThat(roomFurnitureRepository.findAllByFloorId(secondFloor.getId())).isEmpty();

        insertFloors.execute(dataSource);
        assertThat(roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId)).extracting(RoomFloor::getId)
                .containsExactly(firstFloor.getId(), secondFloor.getId());
    }

    private Member saveMember() {
        return memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "토글러"));
    }

    private RoomFloor createEmptyFirstFloor() {
        Long roomId = roomService.createDefaultRoom(saveMember(), List.of(), RoomVisibility.SOCIAL_ON);
        return roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId).getFirst();
    }

    private FurnitureVariant defaultVariant(String code) {
        Long typeId = furnitureTypeRepository.findByCode(code).orElseThrow().getId();
        return furnitureVariantRepository.findFirstByFurnitureTypeIdAndStatusOrderById(typeId, CatalogStatus.ACTIVE)
                .orElseThrow();
    }

    private void assertVariants(String code, Tuple... expected) {
        Long typeId = furnitureTypeRepository.findByCode(code).orElseThrow().getId();
        assertThat(furnitureTypeService.getVariants(typeId))
                .extracting(FurnitureVariantResponse::name, FurnitureVariantResponse::objectNodeName,
                        FurnitureVariantResponse::assetObjectKey, FurnitureVariantResponse::widthUnits,
                        FurnitureVariantResponse::heightUnits)
                .containsExactly(expected);
    }

    private void runMigration(String filename) {
        entityManager.flush();
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/" + filename)).execute(dataSource);
        entityManager.clear();
    }
}
