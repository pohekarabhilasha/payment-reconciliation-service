package com.abhilasha.reconciliation.repository;

import com.abhilasha.reconciliation.model.ProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, String> {
}
