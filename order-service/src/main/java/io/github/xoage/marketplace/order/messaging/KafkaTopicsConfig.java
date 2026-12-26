package io.github.xoage.marketplace.order.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic inventoryCommands() {
        return topic(Topics.INVENTORY_COMMANDS);
    }

    @Bean
    NewTopic inventoryEvents() {
        return topic(Topics.INVENTORY_EVENTS);
    }

    @Bean
    NewTopic paymentCommands() {
        return topic(Topics.PAYMENT_COMMANDS);
    }

    @Bean
    NewTopic paymentEvents() {
        return topic(Topics.PAYMENT_EVENTS);
    }

    private NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic inventoryEventsDlt() {
        return topic(Topics.INVENTORY_EVENTS + ".DLT");
    }

    @Bean
    NewTopic paymentEventsDlt() {
        return topic(Topics.PAYMENT_EVENTS + ".DLT");
    }
}