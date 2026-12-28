package com.fintech.ledger.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * CHANGE (2026-12-24): publishes ledger events to Kafka / MSK.
 * Topic name comes from application.properties (ledger.kafka.topic),
 * which the ConfigMap can override with LEDGER_KAFKA_TOPIC.
 */
@Service
public class LedgerEventProducer {

    private static final Logger log = LoggerFactory.getLogger(LedgerEventProducer.class);

    private final KafkaTemplate<String, String> kafka;
    private final String topic;

    public LedgerEventProducer(KafkaTemplate<String, String> kafka,
                               @Value("${ledger.kafka.topic}") String topic) {
        this.kafka = kafka;
        this.topic = topic;
    }

    public void publish(String key, String eventJson) {
        kafka.send(topic, key, eventJson)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Kafka publish failed topic={} key={}", topic, key, ex);
                    } else {
                        log.info("Kafka published topic={} key={} offset={}",
                                topic, key, result.getRecordMetadata().offset());
                    }
                });
    }
}
