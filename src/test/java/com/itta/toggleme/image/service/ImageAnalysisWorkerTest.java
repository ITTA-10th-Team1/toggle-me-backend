package com.itta.toggleme.image.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisModelResult;
import com.itta.toggleme.image.domain.ImageAnalysisModelResult.Candidate;
import com.itta.toggleme.image.domain.ImageAnalysisModelResult.Tags;
import com.itta.toggleme.image.domain.ImageAnalysisResult;
import com.itta.toggleme.image.domain.ImageAnalysisResult.FurnitureCandidate;
import com.itta.toggleme.image.domain.ImageAnalysisStatus;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.room.domain.CatalogStatus;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.test.util.ReflectionTestUtils;

class ImageAnalysisWorkerTest {

    private final ImageService imageService = mock(ImageService.class);
    private final ImageAnalysisRepository imageAnalysisRepository = mock(ImageAnalysisRepository.class);
    private final FurnitureTypeRepository furnitureTypeRepository = mock(FurnitureTypeRepository.class);

    @Test
    void 분석_중_오류가_나면_실패로_저장한다() {
        ImageAnalysisWorker worker = new ImageAnalysisWorker(
                mock(ChatClient.Builder.class), imageService, imageAnalysisRepository, furnitureTypeRepository);
        ImageAnalysis analysis = prepareAnalysis("images/7/a.heic", null);
        given(imageService.download("images/7/a.heic")).willThrow(new IllegalStateException("S3 down"));

        worker.analyze(1L);

        assertThat(analysis.getStatus()).isEqualTo(ImageAnalysisStatus.FAILED);
        verify(imageAnalysisRepository).save(analysis);
    }

    @Test
    void 모델이_빈_응답을_주면_실패로_저장한다() {
        ImageAnalysis analysis = analyzeWith(null, ImageAnalysisModelResult.class, null);

        assertThat(analysis.getStatus()).isEqualTo(ImageAnalysisStatus.FAILED);
        assertThat(analysis.getResult()).isNull();
    }

    @Test
    void 가구별_지침이_있으면_공통_규칙_뒤에_붙인다() {
        String prompt = ImageAnalysisWorker.promptFor(FurnitureType.create("fridge", "냉장고", 1));

        assertThat(prompt).contains("태그 3개", "음식에 집중").doesNotContain("candidates");
        assertThat(ImageAnalysisWorker.promptFor(FurnitureType.create("mirror", "거울", 2))).contains("입은 옷에 집중");
    }

    @Test
    void 거울_지침에는_검색어_규칙이_있고_다른_가구에는_없다() {
        String mirror = ImageAnalysisWorker.promptFor(FurnitureType.create("mirror", "거울", 2));

        assertThat(mirror).contains("searchQueries", "계절, 색, 핏, 옷 종류 순서", "브랜드명", "20자 이내");
        assertThat(ImageAnalysisWorker.promptFor(FurnitureType.create("fridge", "냉장고", 1))).doesNotContain("쇼핑몰");
    }

    @Test
    void 가구를_지정하면_태그를_저장하고_거울에서만_검색어를_저장한다() {
        Tags model = new Tags(List.of("#데일리"), List.of("가을 베이지 코트"));

        ImageAnalysisResult mirror = analyzeWith("mirror", Tags.class, model).getResult();
        ImageAnalysisResult fridge = analyzeWith("fridge", Tags.class, model).getResult();

        assertThat(mirror.tags()).containsExactly("#데일리");
        assertThat(mirror.searchQueries()).containsExactly("가을 베이지 코트");
        assertThat(mirror.candidates()).isEmpty();
        assertThat(fridge.tags()).containsExactly("#데일리");
        assertThat(fridge.searchQueries()).isEmpty();
        assertThat(fridge.candidates()).isEmpty();
    }

    @Test
    void 책장_지침은_책_정보_태그를_안내하고_검색어_규칙은_없다() {
        String prompt = ImageAnalysisWorker.promptFor(FurnitureType.create("bookshelf", "책장", 3));

        assertThat(prompt).contains("태그 3개", "책에 집중", "책 제목", "장르", "분위기");
        assertThat(prompt).doesNotContain("쇼핑몰", "검색어를");
    }

    @Test
    void 책장은_검색어를_저장하지_않는다() {
        Tags model = new Tags(List.of("#소설"), List.of("가을 베이지 코트"));

        ImageAnalysisResult result = analyzeWith("bookshelf", Tags.class, model).getResult();

        assertThat(result.searchQueries()).isEmpty();
        assertThat(result.tags()).containsExactly("#소설");
    }

    @Test
    void 지침이_없는_가구를_지정하면_공통_규칙만_쓴다() {
        String prompt = ImageAnalysisWorker.promptFor(FurnitureType.create("desk", "책상", 3));

        assertThat(prompt).contains("태그 3개").doesNotContain("집중", "candidates");
    }

    @Test
    void 자동_모드_프롬프트에는_모든_가구_코드와_지침이_들어간다() {
        String prompt = ImageAnalysisWorker.autoPromptFor(FurnitureTagGuide.all().keySet());

        assertThat(prompt).contains("candidates에 최대 2개", "음식 스크린샷")
                .contains("사람 얼굴이 중심인 셀카면 candidates를 빈 배열로 둔다.")
                .doesNotContain("box", "박스");
        FurnitureTagGuide.all().forEach((code, guide) ->
                assertThat(prompt).contains("- " + code + ": " + guide.replace('\n', ' ')));
    }

    @Test
    void 자동_모드는_조회한_고유_후보_두_개를_저장하고_첫_후보_값을_최상위에도_둔다() {
        given(furnitureTypeRepository.findAllByStatusOrderByDisplayOrder(CatalogStatus.ACTIVE))
                .willReturn(List.of(furniture("fridge", 1L), furniture("mirror", 2L), furniture("bookshelf", 3L)));
        ImageAnalysisModelResult model = new ImageAnalysisModelResult(List.of(
                new Candidate("unknown", List.of("모르는 가구"), List.of()),
                new Candidate("tv", List.of("비활성 가구"), List.of()),
                new Candidate("mirror", List.of(" 데일리 ", "#데일리", "코트"), List.of(" 가을 베이지 코트 ")),
                new Candidate("mirror", List.of("중복 후보"), List.of("다른 검색어")),
                new Candidate("fridge", List.of("파스타"), List.of("버릴 검색어")),
                new Candidate("bookshelf", List.of("세 번째 유효 후보"), List.of())
        ));

        ImageAnalysisResult result = analyzeWith(null, ImageAnalysisModelResult.class, model).getResult();

        assertThat(result.candidates()).containsExactly(
                new FurnitureCandidate(2L, "mirror", List.of("#데일리", "#코트"), List.of("가을 베이지 코트")),
                new FurnitureCandidate(1L, "fridge", List.of("#파스타"), List.of())
        );
        assertThat(result.tags()).containsExactly("#데일리", "#코트");
        assertThat(result.searchQueries()).containsExactly("가을 베이지 코트");
        verify(furnitureTypeRepository).findAllByStatusOrderByDisplayOrder(CatalogStatus.ACTIVE);
    }

    @Test
    void 자동_모드에서_후보가_비어도_완료한다() {
        ImageAnalysis analysis = analyzeWith(null, ImageAnalysisModelResult.class,
                new ImageAnalysisModelResult(List.of()));

        assertThat(analysis.getStatus()).isEqualTo(ImageAnalysisStatus.COMPLETED);
        assertThat(analysis.getResult()).isEqualTo(new ImageAnalysisResult(List.of(), List.of(), List.of()));
        verify(furnitureTypeRepository).findAllByStatusOrderByDisplayOrder(CatalogStatus.ACTIVE);
    }

    @Test
    void 자동_모드에서_모델이_박스를_추천해도_빈_결과로_완료한다() {
        ImageAnalysisModelResult model = new ImageAnalysisModelResult(
                List.of(new Candidate(FurnitureType.BOX_CODE, List.of("박스 태그"), List.of("박스 검색어"))));

        ImageAnalysis analysis = analyzeWith(null, ImageAnalysisModelResult.class, model);

        assertThat(analysis.getStatus()).isEqualTo(ImageAnalysisStatus.COMPLETED);
        assertThat(analysis.getResult()).isEqualTo(new ImageAnalysisResult(List.of(), List.of(), List.of()));
        verify(furnitureTypeRepository).findAllByStatusOrderByDisplayOrder(CatalogStatus.ACTIVE);
    }

    private <T> ImageAnalysis analyzeWith(String furnitureCode, Class<T> modelType, T modelOutput) {
        ChatClient chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        given(builder.build()).willReturn(chatClient);
        ChatClient.CallResponseSpec response = chatClient.prompt().user(any(Consumer.class)).call();
        given(response.entity(modelType)).willReturn(modelOutput);
        ImageAnalysisWorker worker = new ImageAnalysisWorker(
                builder, imageService, imageAnalysisRepository, furnitureTypeRepository);
        String key = "images/7/a.jpg";
        ImageAnalysis analysis = prepareAnalysis(key, furnitureCode);
        given(imageService.createViewUrl(key)).willReturn("https://view/" + key);

        worker.analyze(1L);

        verify(response).entity(modelType);
        verify(imageAnalysisRepository).save(analysis);
        return analysis;
    }

    private ImageAnalysis prepareAnalysis(String key, String furnitureCode) {
        FurnitureType furnitureType = furnitureCode == null ? null : FurnitureType.create(furnitureCode, "가구", 1);
        ImageAnalysis analysis = ImageAnalysis.request(null, key, furnitureType);
        ReflectionTestUtils.setField(analysis, "createdAt", Instant.now());
        given(imageAnalysisRepository.findByIdWithFurnitureType(1L)).willReturn(Optional.of(analysis));
        return analysis;
    }

    private FurnitureType furniture(String code, Long furnitureTypeId) {
        FurnitureType type = FurnitureType.create(code, "가구", 1);
        ReflectionTestUtils.setField(type, "id", furnitureTypeId);
        return type;
    }
}
