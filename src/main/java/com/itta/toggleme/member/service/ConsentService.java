package com.itta.toggleme.member.service;

import com.itta.toggleme.member.config.ConsentProperties;
import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.exception.AiConsentRequiredException;
import com.itta.toggleme.member.exception.ConsentRequiredException;
import com.itta.toggleme.member.exception.ConsentRequiredTypeException;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.repository.MemberConsentRepository;
import com.itta.toggleme.member.repository.MemberRepository;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(ConsentProperties.class)
@Transactional(readOnly = true)
public class ConsentService {

    private final MemberConsentRepository consentRepository;
    private final MemberRepository memberRepository;
    private final ConsentProperties properties;

    @Transactional
    public void agree(Long memberId, Set<ConsentType> types) {
        lockMember(memberId);
        for (ConsentType type : types) {
            consentRepository.agree(memberId, type.name(), properties.versions().get(type));
        }
    }

    @Transactional
    public void withdraw(Long memberId, ConsentType type) {
        if (type.isRequired()) {
            throw new ConsentRequiredTypeException();
        }
        lockMember(memberId);
        consentRepository.withdraw(memberId, type.name(), properties.versions().get(type));
    }

    public ConsentStatus getStatus(Long memberId) {
        Map<ConsentType, String> versions = properties.versions();
        Set<ConsentType> agreed = EnumSet.noneOf(ConsentType.class);
        consentRepository.findAllByMemberIdAndWithdrawnAtIsNullAndVersionIn(memberId, versions.values())
                .forEach(consent -> {
                    ConsentType type = consent.getType();
                    if (versions.get(type).equals(consent.getVersion())) {
                        agreed.add(type);
                    }
                });
        List<ConsentType> missingConsents = Arrays.stream(ConsentType.values())
                .filter(ConsentType::isRequired)
                .filter(type -> !agreed.contains(type))
                .toList();
        return new ConsentStatus(missingConsents, agreed.contains(ConsentType.AI_PHOTO));
    }

    public void requireRequired(Long memberId) {
        if (!getStatus(memberId).missingConsents().isEmpty()) {
            throw new ConsentRequiredException();
        }
    }

    public void requireAiPhoto(Long memberId) {
        if (!getStatus(memberId).aiPhotoConsented()) {
            throw new AiConsentRequiredException();
        }
    }

    private void lockMember(Long memberId) {
        // 같은 회원의 동의·철회가 여러 행의 잠금을 나눠 잡아 교착되지 않게 한다.
        memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new);
    }

    public record ConsentStatus(List<ConsentType> missingConsents, boolean aiPhotoConsented) {
    }
}
