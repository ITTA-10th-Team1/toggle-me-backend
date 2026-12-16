package com.itta.toggleme.image.repository;

import com.itta.toggleme.image.domain.ImageAnalysisReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImageAnalysisReportRepository extends JpaRepository<ImageAnalysisReport, Long> {

    boolean existsByImageAnalysisId(Long imageAnalysisId);

    @EntityGraph(attributePaths = {"imageAnalysis", "imageAnalysis.member", "imageAnalysis.furnitureType"})
    Page<ImageAnalysisReport> findAllBy(Pageable pageable);
}
