package com.bank.system.infra.payment

import com.bank.system.domain.payment.PaymentStatus
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface PaymentJpaRepository : JpaRepository<PaymentJpaEntity, Long> {
    fun findByPaymentKey(paymentKey: String): PaymentJpaEntity?
    fun findByOrderId(orderId: String): PaymentJpaEntity?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentJpaEntity p WHERE p.orderId = :orderId")
    fun findByOrderIdWithLock(@Param("orderId") orderId: String): PaymentJpaEntity?

    fun findByStatus(status: PaymentStatus): List<PaymentJpaEntity>

    fun findByStatusAndUpdatedAtBefore(status: PaymentStatus, cutoffTime: LocalDateTime): List<PaymentJpaEntity>
}