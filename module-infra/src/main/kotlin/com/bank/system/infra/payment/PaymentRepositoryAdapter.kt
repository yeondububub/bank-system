package com.bank.system.infra.payment

import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentRepository
import com.bank.system.domain.payment.PaymentStatus
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class PaymentRepositoryAdapter(
    private val jpaRepository: PaymentJpaRepository
) : PaymentRepository {

    override fun save(payment: Payment): Payment {
        val entity = PaymentJpaEntity(
            id = requireNotNull(payment.id) { "Payment ID는 필수입니다." },
            paymentKey = payment.paymentKey,
            orderId = payment.orderId,
            orderName = payment.orderName,
            buyerId = payment.buyerId,
            amount = payment.amount,
            balanceAmount = payment.balanceAmount,
            pendingCancelAmount = payment.pendingCancelAmount,
            lastCancelReason = payment.lastCancelReason,
            method = payment.method,
            status = payment.status,
            accountId = payment.accountId,
            cardId = payment.cardId,
            installmentMonths = payment.installmentMonths,
            pgApprovalNumber = payment.pgApprovalNumber,
            approvedAt = payment.approvedAt,
            createdAt = payment.createdAt,
            updatedAt = payment.updatedAt
        )

        val savedEntity = jpaRepository.save(entity)

        return toDomain(savedEntity)
    }

    override fun findById(id: Long): Payment? {
        val entity = jpaRepository.findByIdOrNull(id) ?: return null
        return toDomain(entity)
    }

    override fun findByPaymentKey(paymentKey: String): Payment? {
        val entity = jpaRepository.findByPaymentKey(paymentKey) ?: return null
        return toDomain(entity)
    }

    override fun findByOrderId(orderId: String): Payment? {
        val entity = jpaRepository.findByOrderId(orderId) ?: return null
        return toDomain(entity)
    }

    override fun findByOrderIdWithLock(orderId: String): Payment? {
        val entity = jpaRepository.findByOrderIdWithLock(orderId) ?: return null
        return toDomain(entity)
    }

    override fun findByStatus(status: PaymentStatus): List<Payment> {
        return jpaRepository.findByStatus(status).map { toDomain(it) }
    }

    override fun findByStatusAndUpdatedAtBefore(status: PaymentStatus, cutoffTime: LocalDateTime): List<Payment> {
        return jpaRepository.findByStatusAndUpdatedAtBefore(status, cutoffTime).map { toDomain(it) }
    }

    private fun toDomain(entity: PaymentJpaEntity): Payment {
        return Payment(
            id = entity.id,
            orderId = entity.orderId,
            buyerId = entity.buyerId,
            amount = entity.amount,
            status = entity.status,
            accountId = entity.accountId,
            cardId = entity.cardId,
            paymentKey = entity.paymentKey,
            orderName = entity.orderName,
            method = entity.method,
            installmentMonths = entity.installmentMonths,
            pgApprovalNumber = entity.pgApprovalNumber,
            balanceAmount = entity.balanceAmount,
            pendingCancelAmount = entity.pendingCancelAmount,
            lastCancelReason = entity.lastCancelReason,
            approvedAt = entity.approvedAt,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt
        )
    }
}
