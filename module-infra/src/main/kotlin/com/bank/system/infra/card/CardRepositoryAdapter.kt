package com.bank.system.infra.card

import com.bank.system.domain.card.Card
import com.bank.system.domain.card.CardRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Repository

@Repository
class CardRepositoryAdapter(
    private val jpaRepository: CardJpaRepository
) : CardRepository {

    override fun save(card: Card): Card {
        val entity = CardJpaEntity(
            id = requireNotNull(card.id) { "Card ID는 필수입니다." },
            ownerId = card.ownerId,
            cardCompany = card.cardCompany,
            maskedCardNumber = card.maskedCardNumber,
            cardType = card.cardType,
            expiryYear = card.expiryYear,
            expiryMonth = card.expiryMonth,
            creditLimit = card.creditLimit,
            usedAmount = card.usedAmount,
            status = card.status,
            billingKey = card.billingKey,
            createdAt = card.createdAt,
            updatedAt = card.updatedAt
        )
        return toDomain(jpaRepository.save(entity))
    }

    override fun findById(id: Long): Card? {
        return jpaRepository.findByIdOrNull(id)?.let { toDomain(it) }
    }

    override fun findByIdWithLock(id: Long): Card? {
        return jpaRepository.findByIdWithLock(id)?.let { toDomain(it) }
    }

    override fun findAllByOwnerId(ownerId: Long): List<Card> {
        return jpaRepository.findAllByOwnerId(ownerId).map { toDomain(it) }
    }

    override fun findByBillingKey(billingKey: String): Card? {
        return jpaRepository.findByBillingKey(billingKey)?.let { toDomain(it) }
    }

    private fun toDomain(entity: CardJpaEntity): Card {
        return Card(
            id = entity.id,
            ownerId = entity.ownerId,
            cardCompany = entity.cardCompany,
            maskedCardNumber = entity.maskedCardNumber,
            cardType = entity.cardType,
            expiryYear = entity.expiryYear,
            expiryMonth = entity.expiryMonth,
            creditLimit = entity.creditLimit,
            usedAmount = entity.usedAmount,
            status = entity.status,
            billingKey = entity.billingKey,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt
        )
    }
}
