package com.offertrust.repo;

import com.offertrust.domain.FraudReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface FraudReportRepository extends JpaRepository<FraudReport, UUID> {
    List<FraudReport> findAllByOrderByCreatedAtDesc();

    List<FraudReport> findByReporterIdOrderByCreatedAtDesc(UUID reporterId);
}
