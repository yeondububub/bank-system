package com.bank.system.infra.payment

import com.bank.system.domain.payment.PaymentStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table

@Entity
@Table(
    name = "payments",
    indexes = [
        Index(name = "idx_payments_status_updated_at", columnList = "status, updated_at")
    ]
)
class PaymentJpaEntity(
    @Id
    val id: Long,

    @Column(nullable = false, unique = true)
    val orderId: String,

    @Column(nullable = false)
    val buyerId: Long,

    @Column(nullable = false)
    val amount: Long,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: PaymentStatus,

    @Column(nullable = true)
    var accountId: Long? = null,

    @Column(nullable = false)
    val createdAt: java.time.LocalDateTime,

    @Column(nullable = false)
    var updatedAt: java.time.LocalDateTime
)
