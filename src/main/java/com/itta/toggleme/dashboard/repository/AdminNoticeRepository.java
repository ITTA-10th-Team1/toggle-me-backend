package com.itta.toggleme.dashboard.repository;

import com.itta.toggleme.dashboard.domain.AdminNotice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminNoticeRepository extends JpaRepository<AdminNotice, Long> {
}
