package io.github.xoage.marketplace.payment.messaging;

import io.github.xoage.marketplace.payment.messaging.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicsConfig {

    @Bean
    NewTopic inventoryCommands() {
        return TopicBuilder.name(Topics.INVENTORY_COMMANDS).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic inventoryEvents() {
        return TopicBuilder.name(Topics.INVENTORY_EVENTS).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic inventoryCommandsDlt() {
        return TopicBuilder.name(Topics.INVENTORY_COMMANDS + ".DLT").partitions(1).replicas(1).build();
    }
}