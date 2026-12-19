package com.itta.toggleme.image.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.itta.toggleme.image.config.S3Properties;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.service.ConsentService;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Error;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@ExtendWith(OutputCaptureExtension.class)
class ImageServiceTest {

    @ParameterizedTest
    @ValueSource(ints = {403, 404})
    void S3_HEAD에서_객체를_읽을_수_없으면_업로드를_확인하지_못한_것으로_처리한다(int statusCode) {
        S3Client s3Client = mock(S3Client.class);
        given(s3Client.headObject(ArgumentMatchers.<Consumer<HeadObjectRequest.Builder>>any()))
                .willThrow(S3Exception.builder().statusCode(statusCode).build());
        ImageService imageService = new ImageService(s3Client, mock(S3Presigner.class),
                new S3Properties("ap-northeast-2", "test-bucket"), mock(ConsentService.class),
                mock(MemberRepository.class));

        assertThat(imageService.isUploadedBy(7L, "images/7/missing.jpg")).isFalse();
    }

    @Test
    void 탈퇴_접두사에_속한_프로필과_기록_사진을_모두_지운다() {
        S3Client s3Client = mock(S3Client.class);
        String prefix = "images/7/";
        String profileKey = prefix + "profile.jpg";
        String itemKey = prefix + "item.jpg";
        ListObjectsV2Iterable pages = mock(ListObjectsV2Iterable.class);
        given(pages.iterator()).willReturn(List.of(ListObjectsV2Response.builder().contents(
                S3Object.builder().key(profileKey).build(), S3Object.builder().key(itemKey).build()
        ).build()).iterator());
        given(s3Client.listObjectsV2Paginator(ArgumentMatchers.<Consumer<ListObjectsV2Request.Builder>>any()))
                .willAnswer(call -> {
                    ListObjectsV2Request.Builder request = ListObjectsV2Request.builder();
                    call.<Consumer<ListObjectsV2Request.Builder>>getArgument(0).accept(request);
                    assertThat(request.build().prefix()).isEqualTo(prefix);
                    return pages;
                });
        given(s3Client.deleteObjects(ArgumentMatchers.<Consumer<DeleteObjectsRequest.Builder>>any()))
                .willAnswer(call -> {
                    DeleteObjectsRequest.Builder request = DeleteObjectsRequest.builder();
                    call.<Consumer<DeleteObjectsRequest.Builder>>getArgument(0).accept(request);
                    assertThat(request.build().delete().objects()).extracting(object -> object.key())
                            .containsExactlyInAnyOrder(profileKey, itemKey);
                    return DeleteObjectsResponse.builder().build();
                });
        ImageService imageService = new ImageService(s3Client, mock(S3Presigner.class),
                new S3Properties("ap-northeast-2", "test-bucket"), mock(ConsentService.class),
                mock(MemberRepository.class));

        imageService.deleteAllUploadedBy(7L);

        verify(s3Client).deleteObjects(ArgumentMatchers.<Consumer<DeleteObjectsRequest.Builder>>any());
    }

    @Test
    void 일부_이미지_삭제에_실패하면_실패_건수만_기록한다(CapturedOutput output) {
        Long memberId = 123456L;
        String key = "images/" + memberId + "/photo.jpg";
        S3Client s3Client = mock(S3Client.class);
        ListObjectsV2Iterable pages = mock(ListObjectsV2Iterable.class);
        given(pages.iterator()).willReturn(List.of(ListObjectsV2Response.builder()
                .contents(S3Object.builder().key(key).build())
                .build()).iterator());
        given(s3Client.listObjectsV2Paginator(ArgumentMatchers.<Consumer<ListObjectsV2Request.Builder>>any()))
                .willReturn(pages);
        given(s3Client.deleteObjects(ArgumentMatchers.<Consumer<DeleteObjectsRequest.Builder>>any()))
                .willReturn(DeleteObjectsResponse.builder()
                        .errors(S3Error.builder().key(key).code("AccessDenied").build())
                        .build());
        ImageService imageService = new ImageService(s3Client, mock(S3Presigner.class),
                new S3Properties("ap-northeast-2", "test-bucket"), mock(ConsentService.class),
                mock(MemberRepository.class));

        assertThatCode(() -> imageService.deleteAllUploadedBy(memberId)).doesNotThrowAnyException();
        assertThat(output.getOut()).contains("Withdrawal image cleanup failed for 1 objects")
                .doesNotContain(key, memberId.toString(), "AccessDenied");
    }
}
