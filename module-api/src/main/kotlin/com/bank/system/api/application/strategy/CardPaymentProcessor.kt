package com.bank.system.api.application.strategy

import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import com.bank.system.domain.card.Card
import com.bank.system.domain.card.CardRepository
import com.bank.system.domain.card.CardStatus
import com.bank.system.domain.exception.CardNotFoundException
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentMethod
import org.springframework.stereotype.Component

@Component
class CardPaymentProcessor(
    private val cardRepository: CardRepository
) : PaymentMethodProcessor {

    override val supportedMethod: PaymentMethod = PaymentMethod.CARD

    override fun reserve(payment: Payment) {
        val card = resolveCardForPaymentWithLock(payment)
        if (card.ownerId != payment.buyerId) {
            throw BusinessException(ErrorCode.ACCESS_DENIED)
        }

        val cardId = requireNotNull(card.id) { "카드 ID가 존재하지 않습니다." }
        card.useLimit(payment.amount)
        payment.prepareApproval(cardId = cardId)

        cardRepository.save(card)
    }

    override fun releaseOnApprovalFail(payment: Payment) {
        val cardId = requireNotNull(payment.cardId) { "결제에 사용된 카드 ID가 존재하지 않습니다." }
        val card = cardRepository.findByIdWithLock(cardId)
            ?: throw CardNotFoundException(cardId)

        card.restoreLimit(payment.amount)
        payment.fail()

        cardRepository.save(card)
    }

    override fun refundOnCancel(payment: Payment, refundedAmount: Long) {
        val cardId = requireNotNull(payment.cardId) { "결제에 사용된 카드 ID가 존재하지 않습니다." }
        val card = cardRepository.findByIdWithLock(cardId)
            ?: throw CardNotFoundException(cardId)

        card.restoreLimit(refundedAmount)
        cardRepository.save(card)
    }

    private fun resolveCardForPaymentWithLock(payment: Payment): Card {
        val requestedCardId = payment.cardId
        if (requestedCardId != null) {
            return cardRepository.findByIdWithLock(requestedCardId)
                ?: throw CardNotFoundException(requestedCardId)
        }

        val activeCard = cardRepository.findAllByOwnerId(payment.buyerId)
            .firstOrNull { it.status == CardStatus.ACTIVE }
            ?: throw CardNotFoundException("buyerId:${payment.buyerId}")
        val activeCardId = requireNotNull(activeCard.id) { "카드 ID가 존재하지 않습니다." }
        return cardRepository.findByIdWithLock(activeCardId) ?: activeCard
    }
}
