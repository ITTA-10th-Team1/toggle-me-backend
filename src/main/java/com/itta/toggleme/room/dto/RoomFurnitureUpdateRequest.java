package com.itta.toggleme.room.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record RoomFurnitureUpdateRequest(
        @NotNull(message = "가구 목록은 필수입니다.")
        List<@NotNull(message = "가구 항목은 비어 있을 수 없습니다.") @Valid Item> furniture
) {

    public record Item(
            @NotNull(message = "가구 종류 ID는 필수입니다.") Long furnitureTypeId,
            @NotNull(message = "가구 디자인 ID는 필수입니다.") Long variantId,
            @NotNull(message = "숨김 여부는 필수입니다.") Boolean hidden,
            // 위치·회전은 선택값이다. 보내지 않으면 저장된 값을 유지한다
            @Valid Position position,
            @Valid Rotation rotationQuaternion
    ) {

        public Item(Long furnitureTypeId, Long variantId, Boolean hidden) {
            this(furnitureTypeId, variantId, hidden, null, null);
        }
    }

    // 방은 수 m 크기다. 100은 다른 회원 화면까지 깨뜨리는 값만 막는 한계다
    public record Position(
            @NotNull(message = "위치 x는 필수입니다.")
            @DecimalMin(value = "-100", message = "위치 값이 범위를 벗어났습니다.")
            @DecimalMax(value = "100", message = "위치 값이 범위를 벗어났습니다.") Double x,
            @NotNull(message = "위치 y는 필수입니다.")
            @DecimalMin(value = "-100", message = "위치 값이 범위를 벗어났습니다.")
            @DecimalMax(value = "100", message = "위치 값이 범위를 벗어났습니다.") Double y,
            @NotNull(message = "위치 z는 필수입니다.")
            @DecimalMin(value = "-100", message = "위치 값이 범위를 벗어났습니다.")
            @DecimalMax(value = "100", message = "위치 값이 범위를 벗어났습니다.") Double z
    ) {
    }

    public record Rotation(
            @NotNull(message = "회전 x는 필수입니다.") Double x,
            @NotNull(message = "회전 y는 필수입니다.") Double y,
            @NotNull(message = "회전 z는 필수입니다.") Double z,
            @NotNull(message = "회전 w는 필수입니다.") Double w
    ) {

        // 회전 쿼터니언은 길이가 1이다. 프론트 반올림(0.7071 등)만큼의 오차는 받는다
        @JsonIgnore
        @AssertTrue(message = "회전값은 길이가 1인 쿼터니언이어야 합니다.")
        public boolean isUnitLength() {
            if (x == null || y == null || z == null || w == null) {
                return true;
            }
            return Math.abs(Math.sqrt(x * x + y * y + z * z + w * w) - 1) < 0.01;
        }
    }
}
