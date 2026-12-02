package com.tattvamedha.moms.records.summary;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClinicalSummaryEventRepository extends JpaRepository<ClinicalSummaryEvent, UUID> {

    List<ClinicalSummaryEvent> findBySummaryIdInOrderByOccurredAtAsc(List<UUID> summaryIds);
}
