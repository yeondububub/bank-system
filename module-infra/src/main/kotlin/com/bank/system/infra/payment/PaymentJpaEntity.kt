package com.bank.system.infra.payment

import com.bank.system.domain.payment.PaymentMethod
import com.bank.system.domain.payment.PaymentStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import java.time.LocalDateTime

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

    @Column(name = "payment_key", nullable = false, unique = true, length = 64)
    val paymentKey: String,

    @Column(nullable = false, unique = true)
    val orderId: String,

    @Column(name = "order_name", nullable = false, length = 100)
    val orderName: String,

    @Column(nullable = false)
    val buyerId: Long,

    @Column(nullable = false)
    val amount: Long,

    @Column(name = "balance_amount", nullable = false)
    var balanceAmount: Long = amount,

    @Column(name = "pending_cancel_amount", nullable = true)
    var pendingCancelAmount: Long? = null,

    @Column(name = "last_cancel_reason", nullable = true, length = 200)
    var lastCancelReason: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    val method: PaymentMethod,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: PaymentStatus,

    @Column(nullable = true)
    var accountId: Long? = null,

    @Column(name = "card_id", nullable = true)
    var cardId: Long? = null,

    @Column(name = "installment_months", nullable = false)
    val installmentMonths: Int = 0,

    @Column(name = "pg_approval_number", nullable = true, length = 32)
    var pgApprovalNumber: String? = null,

    @Column(name = "approved_at", nullable = true)
    var approvedAt: LocalDateTime? = null,

    @Column(nullable = false)
    val createdAt: LocalDateTime,

    @Column(nullable = false)
    var updatedAt: LocalDateTime
)
