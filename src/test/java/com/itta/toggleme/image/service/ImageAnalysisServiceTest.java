package com.itta.toggleme.image.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisStatus;
import com.itta.toggleme.image.dto.ImageAnalysisResponse;
import com.itta.toggleme.image.exception.ImageAnalysisDailyLimitExceededException;
import com.itta.toggleme.image.exception.ImageAnalysisTooManyException;
import com.itta.toggleme.image.exception.ImageAnalysisUnsupportedException;
import com.itta.toggleme.image.exception.ImageInvalidException;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.exception.FurnitureTypeNotFoundException;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

class ImageAnalysisServiceTest {

    private static final String IMAGE_KEY = "images/7/a.jpg";

    private final ImageService imageService = mock(ImageService.class);
    private final ImageAnalysisRepository imageAnalysisRepository = mock(ImageAnalysisRepository.class);
    private final FurnitureTypeRepository furnitureTypeRepository = mock(FurnitureTypeRepository.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final ImageAnalysisService imageAnalysisService = new ImageAnalysisService(
            imageService,
            mock(ImageAnalysisWorker.class),
            imageAnalysisRepository,
            memberRepository,
            furnitureTypeRepository,
            mock(ThreadPoolTaskExecutor.class),
            mock(ThreadPoolTaskExecutor.class),
            mock(ConsentService.class)
    );

    @BeforeEach
    void setUp() {
        given(memberRepository.findById(7L)).willReturn(Optional.of(Member.create("user_test", "회원")));
    }

    @Test
    void 본인이_올리지_않은_이미지는_분석을_요청할_수_없다() {
        given(imageService.isUploadedBy(7L, "images/8/a.jpg")).willReturn(false);

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, "images/8/a.jpg", null))
                .isInstanceOf(ImageInvalidException.class);
        verify(imageAnalysisRepository, never()).save(any());
    }

    @Test
    void 없는_가구로는_분석을_요청할_수_없다() {
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(furnitureTypeRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, 99L))
                .isInstanceOf(FurnitureTypeNotFoundException.class);
        verify(imageAnalysisRepository, never()).save(any());
    }

    @Test
    void 박스는_업로드_확인과_횟수_확인_전에_거절한다() {
        given(furnitureTypeRepository.findById(4L))
                .willReturn(Optional.of(FurnitureType.create(FurnitureType.BOX_CODE, "박스", 4)));

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, 4L))
                .isInstanceOf(ImageAnalysisUnsupportedException.class);
        verifyNoInteractions(imageService, imageAnalysisRepository);
    }

    @Test
    void 같은_사진을_다시_요청하면_진행_중이거나_끝난_분석을_돌려준다() {
        ImageAnalysis existing = ImageAnalysis.request(null, IMAGE_KEY, null);
        ReflectionTestUtils.setField(existing, "id", 5L);
        ReflectionTestUtils.setField(existing, "createdAt", Instant.now());
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(imageAnalysisRepository.findReusable(eq(7L), eq(IMAGE_KEY), isNull(), any())).willReturn(List.of(existing));

        ImageAnalysisResponse response = imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, null);

        assertThat(response.analysisId()).isEqualTo(5L);
        verify(imageAnalysisRepository, never()).save(any());
    }

    @Test
    void 진행_중인_분석이_3건이면_더_요청할_수_없다() {
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(imageAnalysisRepository.findReusable(eq(7L), eq(IMAGE_KEY), isNull(), any())).willReturn(List.of());
        given(imageAnalysisRepository.countByMemberIdAndStatusAndCreatedAtAfter(
                eq(7L), eq(ImageAnalysisStatus.PENDING), any())).willReturn(3L);

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, null))
                .isInstanceOf(ImageAnalysisTooManyException.class);
        verify(imageAnalysisRepository, never()).save(any());
    }

    @Test
    void 오늘_분석이_29번이면_한_번_더_요청할_수_있다() {
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(imageAnalysisRepository.findReusable(eq(7L), eq(IMAGE_KEY), isNull(), any())).willReturn(List.of());
        given(imageAnalysisRepository.countByMemberIdAndCreatedAtGreaterThanEqual(eq(7L), any()))
                .willReturn((long) ImageAnalysisService.DAILY_LIMIT - 1);
        // 하루 한도를 통과해 다음 확인(진행 중 3건)까지 갔는지로 본다
        given(imageAnalysisRepository.countByMemberIdAndStatusAndCreatedAtAfter(
                eq(7L), eq(ImageAnalysisStatus.PENDING), any())).willReturn(3L);

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, null))
                .isInstanceOf(ImageAnalysisTooManyException.class);
    }

    @Test
    void 오늘_분석을_30번_요청했으면_더_요청할_수_없다() {
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(imageAnalysisRepository.findReusable(eq(7L), eq(IMAGE_KEY), isNull(), any())).willReturn(List.of());
        ZoneId seoul = ZoneId.of("Asia/Seoul");
        Instant startOfToday = LocalDate.now(seoul).atStartOfDay(seoul).toInstant();
        given(imageAnalysisRepository.countByMemberIdAndCreatedAtGreaterThanEqual(7L, startOfToday))
                .willReturn((long) ImageAnalysisService.DAILY_LIMIT);

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, null))
                .isInstanceOf(ImageAnalysisDailyLimitExceededException.class);
        verify(imageAnalysisRepository, never()).save(any());
    }

    @Test
    void 게스트는_오늘_분석이_4번이면_한_번_더_요청할_수_있다() {
        given(memberRepository.findById(7L)).willReturn(Optional.of(Member.createGuest("user_guest", "게스트")));
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(imageAnalysisRepository.findReusable(eq(7L), eq(IMAGE_KEY), isNull(), any())).willReturn(List.of());
        given(imageAnalysisRepository.countByMemberIdAndCreatedAtGreaterThanEqual(eq(7L), any()))
                .willReturn((long) ImageAnalysisService.GUEST_DAILY_LIMIT - 1);
        given(imageAnalysisRepository.countByMemberIdAndStatusAndCreatedAtAfter(
                eq(7L), eq(ImageAnalysisStatus.PENDING), any())).willReturn(3L);

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, null))
                .isInstanceOf(ImageAnalysisTooManyException.class);
    }

    @Test
    void 게스트는_오늘_분석을_5번_요청했으면_더_요청할_수_없다() {
        given(memberRepository.findById(7L)).willReturn(Optional.of(Member.createGuest("user_guest", "게스트")));
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(imageAnalysisRepository.findReusable(eq(7L), eq(IMAGE_KEY), isNull(), any())).willReturn(List.of());
        ZoneId seoul = ZoneId.of("Asia/Seoul");
        Instant startOfToday = LocalDate.now(seoul).atStartOfDay(seoul).toInstant();
        given(imageAnalysisRepository.countByMemberIdAndCreatedAtGreaterThanEqual(7L, startOfToday))
                .willReturn((long) ImageAnalysisService.GUEST_DAILY_LIMIT);

        assertThatThrownBy(() -> imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, null))
                .isInstanceOf(ImageAnalysisDailyLimitExceededException.class);
        verify(imageAnalysisRepository, never()).save(any());
    }

    @Test
    void 한도를_넘었어도_같은_사진을_다시_요청하면_기존_분석을_돌려준다() {
        ImageAnalysis existing = ImageAnalysis.request(null, IMAGE_KEY, null);
        ReflectionTestUtils.setField(existing, "id", 5L);
        ReflectionTestUtils.setField(existing, "createdAt", Instant.now());
        given(imageService.isUploadedBy(7L, IMAGE_KEY)).willReturn(true);
        given(imageAnalysisRepository.findReusable(eq(7L), eq(IMAGE_KEY), isNull(), any())).willReturn(List.of(existing));
        given(imageAnalysisRepository.countByMemberIdAndCreatedAtGreaterThanEqual(eq(7L), any()))
                .willReturn((long) ImageAnalysisService.DAILY_LIMIT);

        assertThat(imageAnalysisService.requestAnalysis(7L, IMAGE_KEY, null).analysisId()).isEqualTo(5L);
    }
}
