package com.bank.system.api.config

import com.bank.system.domain.payment.PaymentRepository
import com.bank.system.domain.payment.PaymentService
import com.bank.system.domain.payment.PgPort
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class PaymentDomainConfig {

    @Bean
    fun paymentService(
        paymentRepository: PaymentRepository,
        pgPort: PgPort
    ): PaymentService {
        return PaymentService(paymentRepository, pgPort)
    }
}