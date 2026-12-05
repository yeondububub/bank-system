package com.bank.system.infra.payment

import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class PaymentRepositoryAdapter(
    private val jpaRepository: PaymentJpaRepository
) : PaymentRepository {

    override fun save(payment: Payment): Payment {
        val entity = PaymentJpaEntity(
            id = requireNotNull(payment.id) { "Payment ID는 필수입니다." },
            orderId = payment.orderId,
            buyerId = payment.buyerId,
            amount = payment.amount,
            status = payment.status,
            accountId = payment.accountId,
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

    override fun findByOrderId(orderId: String): Payment? {
        val entity = jpaRepository.findByOrderId(orderId) ?: return null
        return toDomain(entity)
    }

    override fun findByOrderIdWithLock(orderId: String): Payment? {
        val entity = jpaRepository.findByOrderIdWithLock(orderId) ?: return null
        return toDomain(entity)
    }

    override fun findByStatus(status: com.bank.system.domain.payment.PaymentStatus): List<Payment> {
        return jpaRepository.findByStatus(status).map { toDomain(it) }
    }

    private fun toDomain(entity: PaymentJpaEntity): Payment {
        return Payment(
            id = entity.id,
            orderId = entity.orderId,
            buyerId = entity.buyerId,
            amount = entity.amount,
            status = entity.status,
            accountId = entity.accountId,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt
        )
    }
}
