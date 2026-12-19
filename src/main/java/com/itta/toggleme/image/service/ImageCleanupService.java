package com.itta.toggleme.image.service;

import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class ImageCleanupService {

    private final MemberRepository memberRepository;
    private final ItemRepository itemRepository;
    private final ImageService imageService;
    private final TransactionTemplate cleanupTransaction;

    public ImageCleanupService(
            MemberRepository memberRepository,
            ItemRepository itemRepository,
            ImageService imageService,
            PlatformTransactionManager transactionManager
    ) {
        this.memberRepository = memberRepository;
        this.itemRepository = itemRepository;
        this.imageService = imageService;
        this.cleanupTransaction = new TransactionTemplate(transactionManager);
        this.cleanupTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void deleteIfUnusedAfterCommit(Long memberId, String imageKey) {
        if (imageKey == null) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    cleanupTransaction.executeWithoutResult(status -> deleteIfUnused(memberId, imageKey));
                } catch (RuntimeException e) {
                    log.warn("Image cleanup failed after commit: {}", e.getClass().getSimpleName());
                }
            }
        });
    }

    private void deleteIfUnused(Long memberId, String imageKey) {
        // 재연결과 경합하지 않도록 참조를 다시 확인하고 S3를 지울 때까지 같은 회원 행을 잠근다.
        // 이미 탈퇴한 경우에는 탈퇴 처리의 접두사 정리가 담당한다.
        Member member = memberRepository.findByIdForUpdate(memberId).orElse(null);
        if (member != null && !imageKey.equals(member.getProfileObjectKey())
                && !itemRepository.existsByImageKey(imageKey)) {
            imageService.delete(imageKey);
        }
    }
}
