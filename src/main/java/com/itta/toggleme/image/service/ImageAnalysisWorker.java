package com.itta.toggleme.image.service;

import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisModelResult;
import com.itta.toggleme.image.domain.ImageAnalysisResult;
import com.itta.toggleme.image.domain.ImageAnalysisResult.FurnitureCandidate;
import com.itta.toggleme.image.domain.ImageAnalysisStatus;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.room.domain.CatalogStatus;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import java.net.MalformedURLException;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

// 분석 executor 스레드에서 실행된다. Gemini 호출이 수 초 걸려 트랜잭션 밖에서 처리하고 결과만 저장한다
@Slf4j
@Component
public class ImageAnalysisWorker {

    private static final int MAX_CANDIDATES = 2;
    private static final String PROMPT = """
            사용자가 자기 취향을 기록하려고 올린 사진이다. 책, 화장품, 음식, 옷, 영화, 물건 등 무엇이든 될 수 있다.
            사진 속 대상의 색상, 분위기, 스타일, 종류·대상을 보고 기록에 붙일 한국어 태그 3개를 만든다.
            - 각 태그는 #으로 시작하고 15자 이내
            - 사진에서 알아볼 수 있는 구체적인 특징을 우선한다 (예: 책이면 장르·작가, 음식이면 메뉴)
            - searchQueries는 아래에 따로 지시하지 않으면 빈 목록으로 둔다
            """;
    private static final String AUTO_PROMPT = """
            이 사진을 기록할 가구를 아래에서 고른다.
            - 어울리는 가구를 가능성 높은 순서로 candidates에 최대 2개 담는다. 확실하면 1개만 담는다.
            - 어느 가구에도 어울리지 않거나 사람 얼굴이 중심인 셀카면 candidates를 빈 배열로 둔다.
            - 기준은 느슨하게 적용한다. 예를 들어 음식 스크린샷도 fridge에 어울린다.
            - 각 후보의 furniture에 아래 가구 코드를 쓰고 그 가구의 지침에 맞춰 tags를 만든다.
            - searchQueries는 mirror 후보에서만 만든다.
            """;

    private final ChatClient chatClient;
    private final ImageService imageService;
    private final ImageAnalysisRepository imageAnalysisRepository;
    private final FurnitureTypeRepository furnitureTypeRepository;

    public ImageAnalysisWorker(
            ChatClient.Builder chatClientBuilder,
            ImageService imageService,
            ImageAnalysisRepository imageAnalysisRepository,
            FurnitureTypeRepository furnitureTypeRepository
    ) {
        this.chatClient = chatClientBuilder.build();
        this.imageService = imageService;
        this.imageAnalysisRepository = imageAnalysisRepository;
        this.furnitureTypeRepository = furnitureTypeRepository;
    }

    // Gemini는 HEIC를 URL로 받지 않는다. 키 확장자는 ImageService가 업로드 형식으로 정한다
    public static boolean sendsBytes(String imageKey) {
        return imageKey.endsWith(".heic");
    }

    static String autoPromptFor(Set<String> activeCodes) {
        String guides = FurnitureTagGuide.all().entrySet().stream()
                .filter(entry -> activeCodes.contains(entry.getKey()))
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> "- " + entry.getKey() + ": " + entry.getValue().replace('\n', ' '))
                .collect(Collectors.joining("\n"));
        return PROMPT + AUTO_PROMPT + guides;
    }

    static String promptFor(FurnitureType furnitureType) {
        return FurnitureTagGuide.forCode(furnitureType.getCode())
                .map(guide -> PROMPT + guide + "\n")
                .orElse(PROMPT);
    }

    public void analyze(Long analysisId) {
        ImageAnalysis analysis = imageAnalysisRepository.findByIdWithFurnitureType(analysisId).orElse(null);
        if (analysis == null) {
            log.warn("Image analysis {} not found", analysisId);
            return;
        }
        // 대기열에서 60초를 넘긴 요청은 앱이 이미 포기했으므로 Gemini를 호출하지 않는다
        if (analysis.currentStatus(Instant.now()) == ImageAnalysisStatus.FAILED) {
            analysis.fail();
            imageAnalysisRepository.save(analysis);
            return;
        }
        try {
            FurnitureType furnitureType = analysis.getFurnitureType();
            String imageKey = analysis.getImageKey();
            ImageAnalysisResult result = furnitureType == null
                    ? analyzeCandidates(imageKey)
                    : analyzeTags(imageKey, promptFor(furnitureType), furnitureType.getCode());
            // 모델이 빈 응답을 주면 결과 없는 COMPLETED가 되지 않게 실패로 둔다. 앱은 태그 없이 기록을 이어간다
            if (result == null) {
                log.warn("Image analysis {} failed: empty result", analysisId);
                analysis.fail();
            } else {
                analysis.complete(result);
            }
        } catch (RuntimeException | MalformedURLException e) {
            log.warn("Image analysis {} failed: {}", analysisId, e.getClass().getSimpleName());
            analysis.fail();
        }
        imageAnalysisRepository.save(analysis);
    }

    private ImageAnalysisResult analyzeCandidates(String imageKey) throws MalformedURLException {
        Map<String, Long> candidateIds = furnitureTypeRepository.findAllByStatusOrderByDisplayOrder(CatalogStatus.ACTIVE)
                .stream()
                .filter(type -> FurnitureTagGuide.forCode(type.getCode()).isPresent())
                .collect(Collectors.toMap(FurnitureType::getCode, FurnitureType::getId));
        String prompt = autoPromptFor(candidateIds.keySet());
        ImageAnalysisModelResult model = analyzeImage(imageKey, prompt, ImageAnalysisModelResult.class);
        if (model == null) {
            return null;
        }
        List<FurnitureCandidate> candidates = new ArrayList<>(MAX_CANDIDATES);
        Set<String> seen = new HashSet<>();
        for (ImageAnalysisModelResult.Candidate candidate : model.candidates()) {
            String code = candidate.furniture();
            Long furnitureTypeId = candidateIds.get(code);
            if (furnitureTypeId == null || !seen.add(code)) {
                continue;
            }
            candidates.add(new FurnitureCandidate(
                    furnitureTypeId, code, candidate.tags(), searchQueriesFor(code, candidate.searchQueries())));
            if (candidates.size() == MAX_CANDIDATES) {
                break;
            }
        }
        if (candidates.isEmpty()) {
            return new ImageAnalysisResult(List.of(), List.of());
        }
        FurnitureCandidate first = candidates.getFirst();
        return new ImageAnalysisResult(first.tags(), first.searchQueries(), candidates);
    }

    private ImageAnalysisResult analyzeTags(String imageKey, String prompt, String furnitureCode)
            throws MalformedURLException {
        ImageAnalysisModelResult.Tags model = analyzeImage(imageKey, prompt, ImageAnalysisModelResult.Tags.class);
        return model == null ? null
                : new ImageAnalysisResult(model.tags(), searchQueriesFor(furnitureCode, model.searchQueries()));
    }

    private static List<String> searchQueriesFor(String furnitureCode, List<String> queries) {
        return FurnitureTagGuide.createsSearchQueries(furnitureCode) ? queries : List.of();
    }

    private <T> T analyzeImage(String imageKey, String prompt, Class<T> modelType) throws MalformedURLException {
        return sendsBytes(imageKey)
                ? analyzeBytes(imageKey, prompt, modelType)
                : analyzeUrl(imageKey, prompt, modelType);
    }

    private <T> T analyzeUrl(String imageKey, String prompt, Class<T> modelType) throws MalformedURLException {
        MimeType mimeType = MimeType.valueOf(imageKey.endsWith(".png") ? "image/png" : "image/jpeg");
        var imageUrl = URI.create(imageService.createViewUrl(imageKey)).toURL();
        return chatClient.prompt()
                .user(user -> user.text(prompt).media(mimeType, imageUrl))
                .call()
                .entity(modelType);
    }

    private <T> T analyzeBytes(String imageKey, String prompt, Class<T> modelType) {
        ResponseBytes<GetObjectResponse> image = imageService.download(imageKey);
        return chatClient.prompt()
                .user(user -> user.text(prompt).media(
                        MimeType.valueOf(image.response().contentType()),
                        new ByteArrayResource(image.asByteArray())))
                .call()
                .entity(modelType);
    }
}
