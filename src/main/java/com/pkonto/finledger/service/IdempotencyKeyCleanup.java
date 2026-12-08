package com.pkonto.finledger.service;

import com.pkonto.finledger.repository.IdempotencyKeyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

/** Deletes idempotency keys once their retention window has passed. */
@Component
public class IdempotencyKeyCleanup {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyKeyCleanup.class);

    private final IdempotencyKeyRepository keyRepository;
    private final Duration retention;

    public IdempotencyKeyCleanup(
            IdempotencyKeyRepository keyRepository,
            @Value("${finledger.idempotency.retention:PT24H}") Duration retention) {

        this.keyRepository = keyRepository;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "${finledger.idempotency.cleanup-interval:PT1H}")
    @Transactional
    public int deleteExpiredKeys() {
        int deleted = keyRepository.deleteCreatedBefore(LocalDateTime.now().minus(retention));
        if (deleted > 0) {
            log.info("Deleted {} expired idempotency keys", deleted);
        }
        return deleted;
    }
}