package io.github.xoage.marketplace.inventory.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRelay relay;

    public OutboxPublisher(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${inventory.outbox.interval:PT1S}")
    public void publish() {
        try {
            while (relay.publishBatch() > 0) {
                // пока есть что отправлять
            }
        } catch (RuntimeException e) {
            log.error("Outbox: сбой публикации, повтор на следующем тике", e);
        }
    }
}
