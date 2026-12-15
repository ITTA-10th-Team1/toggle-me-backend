package com.itta.toggleme.auth.domain;

public enum EmailVerificationPurpose {
    SIGNUP,
    PASSWORD_RESET,
    /** 코드를 확인하지 않는다. 아이디 안내 메일의 발송 간격·횟수를 세는 기록이다. */
    LOGIN_ID_REMINDER
}
