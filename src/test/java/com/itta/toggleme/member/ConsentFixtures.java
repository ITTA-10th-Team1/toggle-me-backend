package com.itta.toggleme.member;

import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.service.ConsentService;
import java.util.Set;

public final class ConsentFixtures {

    private ConsentFixtures() {
    }

    public static void agreeRequired(ConsentService consentService, Long memberId) {
        consentService.agree(memberId, Set.of(ConsentType.TERMS, ConsentType.PRIVACY, ConsentType.AGE_14));
    }
}
