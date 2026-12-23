package com.forpay.payment;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@ConditionalOnProperty(name = "forpay.messaging.enabled", havingValue = "true", matchIfMissing = true)
class PaymentMessagingConfiguration {
    @Bean
    NewTopic paymentEventsTopic(@Value("${forpay.messaging.payment-events-topic}") String topic) {
        return TopicBuilder.name(topic).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic paymentEventsDeadLetterTopic(@Value("${forpay.messaging.payment-events-topic}") String topic) {
        return TopicBuilder.name(topic + ".DLT").partitions(1).replicas(1).build();
    }

    @Bean
    DefaultErrorHandler paymentEventErrorHandler(
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${forpay.messaging.payment-events-topic}") String topic,
            @Value("${forpay.messaging.consumer-retry-delay}") long retryDelay) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate, (record, exception) -> new org.apache.kafka.common.TopicPartition(topic + ".DLT", 0));
        return new DefaultErrorHandler(recoverer, new FixedBackOff(retryDelay, 2));
    }
}
