package com.bank.system.domain.payment

import java.time.LocalDateTime

interface PaymentRepository {
    fun save(payment: Payment): Payment
    fun findById(id: Long): Payment?
    fun findByPaymentKey(paymentKey: String): Payment?
    fun findByOrderId(orderId: String): Payment?
    fun findByOrderIdWithLock(orderId: String): Payment?
    fun findByStatus(status: PaymentStatus): List<Payment>
    fun findByStatusAndUpdatedAtBefore(status: PaymentStatus, cutoffTime: LocalDateTime): List<Payment>
}