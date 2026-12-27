package com.abhilasha.reconciliation.repository;

import com.abhilasha.reconciliation.model.DeadLetterEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeadLetterEventRepository extends JpaRepository<DeadLetterEvent, Long> {
}
