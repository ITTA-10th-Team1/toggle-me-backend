package com.itta.toggleme.item.domain;

import com.itta.toggleme.global.entity.BaseTimeEntity;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.room.domain.FurnitureType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@DynamicUpdate
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Item extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "furniture_type_id", nullable = false)
    private FurnitureType furnitureType;

    @Column(name = "recorded_on", nullable = false)
    private LocalDate recordedOn;

    @Column(name = "image_key", unique = true, length = 500)
    private String imageKey;

    @Column(name = "link_url", length = 500)
    private String linkUrl;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> linkUrls;

    @Column(name = "link_title", length = 200)
    private String linkTitle;

    @Column(name = "link_thumbnail_url", length = 500)
    private String linkThumbnailUrl;

    @Column(length = 200)
    private String memo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ItemVisibility visibility;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ItemHiddenReason hiddenReason;

    private Instant hiddenAt;

    private Item(
            Member member,
            FurnitureType furnitureType,
            LocalDate recordedOn,
            String imageKey,
            String memo,
            ItemVisibility visibility
    ) {
        this.member = member;
        this.furnitureType = furnitureType;
        this.recordedOn = recordedOn;
        this.imageKey = imageKey;
        this.memo = blankToNull(memo);
        this.visibility = visibility;
    }

    // 메모가 없다는 표현은 null 하나로 맞춘다. 내용이 있는 메모는 공백을 포함해 그대로 둔다
    private static String blankToNull(String memo) {
        return memo == null || memo.isBlank() ? null : memo;
    }

    public static Item record(
            Member member,
            FurnitureType furnitureType,
            LocalDate recordedOn,
            String imageKey,
            String memo,
            ItemVisibility visibility
    ) {
        return new Item(member, furnitureType, recordedOn, imageKey, memo, visibility);
    }

    public static Item recordLink(
            Member member,
            FurnitureType furnitureType,
            LocalDate recordedOn,
            YouTubeLink link,
            String title,
            String memo,
            ItemVisibility visibility
    ) {
        Item item = new Item(member, furnitureType, recordedOn, null, memo, visibility);
        item.linkUrl = link.url();
        item.linkTitle = title;
        item.linkThumbnailUrl = link.thumbnailUrl();
        return item;
    }

    public List<String> getLinkUrls() {
        if (linkUrls != null) {
            return List.copyOf(linkUrls);
        }
        return linkUrl == null ? List.of() : List.of(linkUrl);
    }

    public void replaceLinks(List<YouTubeLink> links) {
        if (links.isEmpty()) {
            this.linkUrls = null;
            this.linkUrl = null;
            this.linkTitle = null;
            this.linkThumbnailUrl = null;
            return;
        }
        YouTubeLink first = links.getFirst();
        if (!Objects.equals(linkUrl, first.url())) {
            this.linkTitle = null;
        }
        this.linkUrls = links.stream().map(YouTubeLink::url).toList();
        this.linkUrl = first.url();
        this.linkThumbnailUrl = first.thumbnailUrl();
    }

    public void hide(ItemHiddenReason reason) {
        if (hiddenReason != reason) {
            hiddenReason = reason;
            hiddenAt = Instant.now();
        }
    }

    public boolean isQuarantined() {
        return hiddenReason != null && hiddenReason.isQuarantined();
    }

    public void unhide() {
        hiddenReason = null;
        hiddenAt = null;
    }

    // null은 바꾸지 않는다. 메모는 빈 문자열(공백 포함)을 주면 지운다
    public void update(String memo, ItemVisibility visibility) {
        if (memo != null) {
            this.memo = blankToNull(memo);
        }
        if (visibility != null) {
            this.visibility = visibility;
        }
    }
}
