package com.bank.system.infra.payment

import org.springframework.data.jpa.repository.JpaRepository

interface PaymentHistoryJpaRepository : JpaRepository<PaymentHistoryJpaEntity, Long> {
}