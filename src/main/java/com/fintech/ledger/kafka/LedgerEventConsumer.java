package com.fintech.ledger.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

/**
 * CHANGE (2026-12-24): consumes payment events from Kafka / MSK.
 * Topic comes from application.properties (ledger.kafka.consumer-topic),
 * which the ConfigMap can override with LEDGER_KAFKA_CONSUMER_TOPIC.
 * For now it only logs; real posting logic goes in handle() later.
 */
@Service
public class LedgerEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(LedgerEventConsumer.class);

    @KafkaListener(topics = "${ledger.kafka.consumer-topic}", groupId = "ledger-service")
    public void handle(String eventJson) {
        log.info("Kafka event received: {}", eventJson);
    }
}
