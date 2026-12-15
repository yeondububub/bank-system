package com.bank.system.infra.card

import com.bank.system.domain.card.CardStatus
import com.bank.system.domain.card.CardType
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
    name = "cards",
    indexes = [
        Index(name = "idx_cards_owner_id", columnList = "owner_id")
    ]
)
class CardJpaEntity(
    @Id
    val id: Long,

    @Column(name = "owner_id", nullable = false)
    val ownerId: Long,

    @Column(name = "card_company", nullable = false, length = 50)
    val cardCompany: String,

    @Column(name = "masked_card_number", nullable = false, length = 30)
    val maskedCardNumber: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "card_type", nullable = false, length = 20)
    val cardType: CardType,

    @Column(name = "expiry_year", nullable = false)
    val expiryYear: Int,

    @Column(name = "expiry_month", nullable = false)
    val expiryMonth: Int,

    @Column(name = "credit_limit", nullable = false)
    val creditLimit: Long,

    @Column(name = "used_amount", nullable = false)
    var usedAmount: Long,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: CardStatus,

    @Column(name = "billing_key", nullable = false, unique = true, length = 64)
    val billingKey: String,

    @Column(name = "created_at", nullable = false)
    val createdAt: LocalDateTime,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: LocalDateTime
)
