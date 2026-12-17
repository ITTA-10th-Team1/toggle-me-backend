package com.itta.toggleme.image.domain;

import com.itta.toggleme.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImageAnalysisReport extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "image_analysis_id", nullable = false, unique = true)
    private ImageAnalysis imageAnalysis;

    @Column(name = "category_reported", nullable = false)
    private boolean categoryReported;

    @Column(name = "tag_reported", nullable = false)
    private boolean tagReported;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ImageAnalysisReportReason reason;

    private ImageAnalysisReport(
            ImageAnalysis imageAnalysis, Set<ImageAnalysisReportTarget> targets, ImageAnalysisReportReason reason
    ) {
        this.imageAnalysis = imageAnalysis;
        this.categoryReported = targets.contains(ImageAnalysisReportTarget.CATEGORY);
        this.tagReported = targets.contains(ImageAnalysisReportTarget.TAG);
        this.reason = reason;
    }

    public static ImageAnalysisReport submit(
            ImageAnalysis imageAnalysis, Set<ImageAnalysisReportTarget> targets, ImageAnalysisReportReason reason
    ) {
        return new ImageAnalysisReport(imageAnalysis, targets, reason);
    }

    public List<ImageAnalysisReportTarget> getTargets() {
        List<ImageAnalysisReportTarget> targets = new ArrayList<>(2);
        if (categoryReported) {
            targets.add(ImageAnalysisReportTarget.CATEGORY);
        }
        if (tagReported) {
            targets.add(ImageAnalysisReportTarget.TAG);
        }
        return targets;
    }
}
