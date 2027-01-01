package com.itta.toggleme.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // global
    INVALID_INPUT_VALUE(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 경로를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 Content-Type입니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다."),

    CONTENT_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "사용할 수 없는 표현이 포함되어 있습니다."),

    // auth
    INVALID_KAKAO_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 카카오 토큰입니다."),
    KAKAO_API_ERROR(HttpStatus.BAD_GATEWAY, "카카오 서버와 통신 중 오류가 발생했습니다."),
    INVALID_GOOGLE_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 구글 토큰입니다."),
    GOOGLE_API_ERROR(HttpStatus.BAD_GATEWAY, "구글 서버와 통신 중 오류가 발생했습니다."),
    GUEST_ONLY(HttpStatus.CONFLICT, "게스트 계정만 전환할 수 있습니다."),
    SOCIAL_ACCOUNT_ALREADY_LINKED(HttpStatus.CONFLICT, "이미 다른 회원이 사용 중인 계정입니다. 해당 계정으로 로그인해 주세요."),
    GUEST_SIGNUP_TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 다시 시도해 주세요."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 Refresh Token입니다."),
    LOGIN_ID_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다."),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    CREDENTIALS_INVALID(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다."),
    LOGIN_TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "로그인 시도가 너무 많습니다. 15분 뒤에 다시 시도해 주세요."),
    EMAIL_VERIFICATION_CODE_INVALID(HttpStatus.BAD_REQUEST, "인증 코드가 올바르지 않습니다."),
    EMAIL_VERIFICATION_CODE_EXPIRED(HttpStatus.BAD_REQUEST, "인증 코드가 만료되었습니다. 코드를 다시 요청해 주세요."),
    EMAIL_VERIFICATION_TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS,
            "인증 코드 요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."),
    EMAIL_VERIFICATION_TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS,
            "인증 코드를 여러 번 잘못 입력했습니다. 코드를 다시 요청해 주세요."),
    EMAIL_VERIFICATION_REQUIRED(HttpStatus.BAD_REQUEST, "이메일 인증이 필요합니다."),
    EMAIL_SEND_FAILED(HttpStatus.BAD_GATEWAY, "인증 메일을 보내지 못했습니다. 잠시 후 다시 시도해 주세요."),
    // 401이면 앱이 토큰 만료로 보고 갱신을 시도하므로 400으로 돌려준다
    CURRENT_PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다."),
    LOCAL_ACCOUNT_REQUIRED(HttpStatus.BAD_REQUEST, "아이디로 가입한 계정만 비밀번호를 바꿀 수 있습니다."),

    // member
    HANDLE_GENERATION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "회원 핸들 생성에 실패했습니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."),
    MEMBER_SUSPENDED(HttpStatus.FORBIDDEN, "이용이 정지된 회원입니다."),
    HANDLE_INVALID(HttpStatus.BAD_REQUEST, "핸들 형식이 올바르지 않습니다."),
    HANDLE_RESERVED(HttpStatus.BAD_REQUEST, "사용할 수 없는 핸들입니다."),
    HANDLE_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 사용 중인 핸들입니다."),
    MEMBER_PROFILE_IMAGE_INVALID(HttpStatus.BAD_REQUEST, "사용할 수 없는 프로필 사진입니다."),
    MEMBER_PROFILE_REQUIRED(HttpStatus.CONFLICT, "프로필 설정을 먼저 완료해야 합니다."),
    MEMBER_ONBOARDING_ALREADY_COMPLETED(HttpStatus.CONFLICT, "온보딩이 완료된 회원은 프로필을 변경할 수 없습니다."),
    MEMBER_ONBOARDING_REQUIRED(HttpStatus.CONFLICT, "온보딩을 먼저 완료해야 합니다."),
    CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "필수 동의를 먼저 완료해야 합니다."),
    CONSENT_REQUIRED_TYPE(HttpStatus.BAD_REQUEST, "필수 동의는 철회할 수 없습니다. 회원 탈퇴를 이용해 주세요."),
    AI_CONSENT_REQUIRED(HttpStatus.FORBIDDEN, "AI 추천을 사용하려면 AI 사진 분석에 동의해야 합니다."),
    // 401이면 앱이 토큰 재발급 흐름을 타므로 400으로 둔다
    WITHDRAWAL_REAUTH_FAILED(HttpStatus.BAD_REQUEST, "본인 확인에 실패했습니다. 다시 시도해 주세요."),

    // follow
    FOLLOW_SELF(HttpStatus.BAD_REQUEST, "자기 자신은 팔로우할 수 없습니다."),

    BLOCK_SELF(HttpStatus.BAD_REQUEST, "자기 자신은 차단할 수 없습니다."),

    // 신고
    REPORT_SELF(HttpStatus.BAD_REQUEST, "자신이나 자신의 기록은 신고할 수 없습니다."),
    REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "신고를 찾을 수 없습니다."),
    REPORT_PENDING_EXISTS(HttpStatus.CONFLICT, "처리하지 않은 신고가 있습니다. 대기 신고를 먼저 처리해 주세요."),

    // room
    ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "방을 찾을 수 없습니다."),
    ROOM_STYLE_NOT_FOUND(HttpStatus.INTERNAL_SERVER_ERROR, "기본 방 스타일이 등록되어 있지 않습니다."),
    FURNITURE_TYPE_NOT_FOUND(HttpStatus.NOT_FOUND, "가구 종류를 찾을 수 없습니다."),
    FURNITURE_DESIGN_ALREADY_PLACED(HttpStatus.CONFLICT, "다른 층에 이미 놓은 디자인이에요."),
    FURNITURE_VARIANT_NOT_FOUND(HttpStatus.NOT_FOUND, "가구 디자인을 찾을 수 없습니다."),
    INVALID_FURNITURE_PLACEMENT(HttpStatus.BAD_REQUEST, "가구는 높이를 바꾸거나 기울일 수 없습니다."),
    INVALID_FURNITURE_SELECTION(HttpStatus.BAD_REQUEST, "가구 선택이 올바르지 않습니다."),
    FURNITURE_PLACEMENT_NOT_CONFIGURED(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "가구의 고정 위치가 등록되어 있지 않습니다."
    ),

    // image
    IMAGE_INVALID(HttpStatus.BAD_REQUEST, "사용할 수 없는 이미지입니다."),
    IMAGE_ANALYSIS_UNSUPPORTED(HttpStatus.BAD_REQUEST, "이 가구는 AI 분석을 하지 않습니다."),
    IMAGE_ANALYSIS_NOT_FOUND(HttpStatus.NOT_FOUND, "이미지 분석을 찾을 수 없습니다."),
    IMAGE_ANALYSIS_NOT_COMPLETED(HttpStatus.CONFLICT, "완료된 AI 분석 결과만 신고할 수 있습니다."),
    IMAGE_ANALYSIS_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "분석 요청이 많습니다. 잠시 후 다시 시도해 주세요."),
    IMAGE_ANALYSIS_TOO_MANY(HttpStatus.TOO_MANY_REQUESTS, "진행 중인 분석이 많습니다. 잠시 후 다시 시도해 주세요."),
    IMAGE_ANALYSIS_DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘 사진 분석 횟수를 모두 사용했습니다."),

    // item
    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "아이템을 찾을 수 없습니다."),
    ITEM_IMAGE_INVALID(HttpStatus.BAD_REQUEST, "사용할 수 없는 이미지입니다."),
    ITEM_MEDIA_INVALID(HttpStatus.BAD_REQUEST, "사진을 올려 주세요."),
    ITEM_LINK_INVALID(HttpStatus.BAD_REQUEST, "유튜브 영상 링크만 기록할 수 있어요."),
    ITEM_LINK_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "링크는 TV에만 기록할 수 있어요."),
    ITEM_LINK_AGE_RESTRICTED(HttpStatus.BAD_REQUEST, "연령 제한이 있는 영상은 기록할 수 없어요."),
    ITEM_LINK_PREVIEW_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘 링크 미리보기 횟수를 모두 사용했습니다."),
    ITEM_DAILY_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "하루에 올릴 수 있는 사진 수를 넘었습니다."),
    ITEM_FURNITURE_NOT_SELECTED(HttpStatus.FORBIDDEN, "방에 둔 가구에만 기록할 수 있습니다."),
    ITEM_TAG_INVALID(HttpStatus.BAD_REQUEST, "태그는 1~20자로 입력해 주세요."),
    ITEM_RECOMMENDATION_UNSUPPORTED(HttpStatus.BAD_REQUEST, "이 가구는 AI 추천을 지원하지 않습니다."),
    ITEM_RECOMMENDATION_TAG_REQUIRED(HttpStatus.BAD_REQUEST, "태그가 있는 기록만 AI 추천을 받을 수 있습니다."),
    ITEM_RECOMMENDATION_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘 AI 추천 횟수를 모두 사용했습니다."),
    ITEM_RECOMMENDATION_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "추천을 가져오지 못했습니다. 잠시 후 다시 시도해 주세요."),

    // taste profile
    TASTE_PROFILE_NOT_ENOUGH(HttpStatus.BAD_REQUEST, "최근 30일 공개 기록이 5개 이상이어야 취향 분석을 받을 수 있습니다."),
    TASTE_PROFILE_SUMMARY_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "취향 분석을 가져오지 못했습니다. 잠시 후 다시 시도해 주세요."),
    TASTE_PROFILE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘 취향 분석 횟수를 모두 사용했습니다."),

    // dashboard
    ADMIN_NOTICE_NOT_FOUND(HttpStatus.NOT_FOUND, "공지를 찾을 수 없습니다.");

    private final HttpStatus status;
    private final String message;
}
