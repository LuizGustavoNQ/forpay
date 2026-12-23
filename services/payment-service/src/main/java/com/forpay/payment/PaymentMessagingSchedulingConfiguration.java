package com.forpay.payment;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "forpay.messaging.enabled", havingValue = "true", matchIfMissing = true)
class PaymentMessagingSchedulingConfiguration {}
