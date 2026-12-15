package com.itta.toggleme.auth.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * MAIL_USERNAME이 없을 때 쓰는 개발용 발송기. 메일을 보내지 않고 코드를 로그로 남긴다.
 * 운영(prod)에서는 쓰지 않고, 메일 설정이 없으면 {@link ProductionMailGuard}가 기동을 막는다.
 */
@Slf4j
@Component
@Profile("!prod")
@ConditionalOnExpression("'${spring.mail.username:}'.isBlank()")
public class LogEmailSender implements EmailSender {

    public LogEmailSender() {
        log.warn("메일 설정(MAIL_USERNAME)이 없어 인증 메일을 보내지 않고 코드를 로그로 남깁니다. 로컬 개발용입니다.");
    }

    @Override
    public void sendVerificationCode(String to, String code) {
        log.info("[개발용] 이메일 인증 코드 to={} code={}", to, code);
    }

    @Override
    public void sendPasswordResetCode(String to, String code) {
        log.info("[개발용] 비밀번호 재설정 코드 to={} code={}", to, code);
    }

    @Override
    public void sendLoginId(String to, String loginId) {
        log.info("[개발용] 아이디 안내 to={} loginId={}", to, loginId);
    }
}
