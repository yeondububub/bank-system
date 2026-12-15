package com.bank.system.api.application

import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import com.bank.system.common.util.SnowflakeIdGenerator
import com.bank.system.domain.card.Card
import com.bank.system.domain.card.CardRepository
import com.bank.system.domain.card.CardStatus
import com.bank.system.domain.card.CardType
import com.bank.system.domain.exception.CardExpiredException
import com.bank.system.domain.exception.CardNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class CardService(
    private val cardRepository: CardRepository,
    private val snowflakeIdGenerator: SnowflakeIdGenerator
) {

    @Transactional
    fun registerCard(
        ownerId: Long,
        rawCardNumber: String,
        cardCompany: String,
        cardType: CardType,
        expiryYear: Int,
        expiryMonth: Int,
        creditLimit: Long
    ): Card {
        val maskedNumber = Card.maskCardNumber(rawCardNumber)
        val card = Card(
            id = snowflakeIdGenerator.nextId(),
            ownerId = ownerId,
            cardCompany = cardCompany,
            maskedCardNumber = maskedNumber,
            cardType = cardType,
            expiryYear = expiryYear,
            expiryMonth = expiryMonth,
            creditLimit = creditLimit
        )
        if (card.isExpired()) {
            throw CardExpiredException()
        }
        return cardRepository.save(card)
    }

    @Transactional(readOnly = true)
    fun getActiveCards(ownerId: Long): List<Card> {
        return cardRepository.findAllByOwnerId(ownerId)
            .filter { it.status != CardStatus.DELETED }
    }

    @Transactional
    fun deleteCard(cardId: Long, requesterId: Long, isAdmin: Boolean) {
        val card = cardRepository.findByIdWithLock(cardId)
            ?: throw CardNotFoundException(cardId)

        if (!isAdmin && card.ownerId != requesterId) {
            throw BusinessException(ErrorCode.ACCESS_DENIED)
        }

        card.delete()
        cardRepository.save(card)
    }
}
