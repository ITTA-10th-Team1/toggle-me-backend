package com.itta.toggleme.image.service;

import com.itta.toggleme.image.config.S3Properties;
import com.itta.toggleme.image.dto.ImageUploadUrlResponse;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.repository.MemberRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImageService {

    private static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(5);
    private static final Duration VIEW_URL_TTL = Duration.ofMinutes(30);
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/heic", "heic"
    );

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final S3Properties properties;
    private final ConsentService consentService;
    private final MemberRepository memberRepository;

    public ImageUploadUrlResponse createUploadUrl(Long memberId, String contentType, long contentLength) {
        if (!memberRepository.existsById(memberId)) {
            throw new MemberNotFoundException();
        }
        consentService.requireRequired(memberId);
        String key = keyPrefix(memberId) + UUID.randomUUID() + "." + EXTENSIONS.get(contentType);
        PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(request -> request
                .signatureDuration(UPLOAD_URL_TTL)
                .putObjectRequest(object -> object
                        .bucket(properties.bucket())
                        .key(key)
                        .contentType(contentType)
                        .contentLength(contentLength)));
        return new ImageUploadUrlResponse(
                presigned.url().toString(),
                key,
                Map.of("Content-Type", contentType, "Content-Length", String.valueOf(contentLength)),
                presigned.expiration()
        );
    }

    public boolean isUploadedBy(Long memberId, String key) {
        if (!key.startsWith(keyPrefix(memberId))) {
            return false;
        }
        try {
            s3Client.headObject(request -> request.bucket(properties.bucket()).key(key));
            return true;
        } catch (S3Exception e) {
            // HEAD는 없는 키에 대해 버킷 목록 권한에 따라 403 또는 404를 반환한다.
            if (e instanceof NoSuchKeyException || e.statusCode() == 403 || e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    public String createViewUrl(String key) {
        return s3Presigner.presignGetObject(request -> request
                        .signatureDuration(VIEW_URL_TTL)
                        .getObjectRequest(object -> object.bucket(properties.bucket()).key(key)))
                .url()
                .toString();
    }

    public ResponseBytes<GetObjectResponse> download(String key) {
        return s3Client.getObjectAsBytes(request -> request.bucket(properties.bucket()).key(key));
    }

    public void delete(String key) {
        s3Client.deleteObject(request -> request.bucket(properties.bucket()).key(key));
    }

    // 회원 탈퇴. 회원 접두사 아래 사진을 모두 지운다(기록 사진과 저장하지 않은 업로드까지). 키는 로그에 남기지 않는다.
    // 목록 한 페이지(최대 1000개)가 일괄 삭제 한 번의 최대 개수와 같다
    public void deleteAllUploadedBy(Long memberId) {
        for (ListObjectsV2Response page : s3Client.listObjectsV2Paginator(request -> request
                .bucket(properties.bucket())
                .prefix(keyPrefix(memberId)))) {
            if (page.contents().isEmpty()) {
                continue;
            }
            List<ObjectIdentifier> objects = page.contents().stream()
                    .map(object -> ObjectIdentifier.builder().key(object.key()).build())
                    .toList();
            DeleteObjectsResponse response = s3Client.deleteObjects(request -> request
                    .bucket(properties.bucket())
                    .delete(delete -> delete.objects(objects).quiet(true)));
            if (!response.errors().isEmpty()) {
                log.warn("Withdrawal image cleanup failed for {} objects", response.errors().size());
            }
        }
    }

    private String keyPrefix(Long memberId) {
        return "images/" + memberId + "/";
    }
}
