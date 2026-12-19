package com.bank.system.api.application

import com.bank.system.api.application.strategy.PaymentMethodProcessor
import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import com.bank.system.common.util.SnowflakeIdGenerator
import com.bank.system.domain.card.CardRepository
import com.bank.system.domain.event.PaymentCanceledEvent
import com.bank.system.domain.event.PaymentCompletedEvent
import com.bank.system.domain.exception.CardNotFoundException
import com.bank.system.domain.exception.PaymentNotFoundException
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentHistory
import com.bank.system.domain.payment.PaymentHistoryRepository
import com.bank.system.domain.payment.PaymentMethod
import com.bank.system.domain.payment.PaymentRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PaymentTransactionService(
    private val paymentRepository: PaymentRepository,
    private val paymentHistoryRepository: PaymentHistoryRepository,
    private val cardRepository: CardRepository,
    private val processors: List<PaymentMethodProcessor>,
    private val eventPublisher: ApplicationEventPublisher,
    private val snowflakeIdGenerator: SnowflakeIdGenerator
) {
    private val processorByMethod: Map<PaymentMethod, PaymentMethodProcessor> by lazy {
        processors.associateBy { it.supportedMethod }
    }

    @Transactional
    fun prepareApproval(
        orderId: String,
        requesterId: Long? = null,
        isAdmin: Boolean = false,
        expectedPaymentKey: String? = null,
        expectedAmount: Long? = null
    ): Payment {
        val payment = paymentRepository.findByOrderIdWithLock(orderId)
            ?: throw PaymentNotFoundException(orderId)

        validatePaymentOwnership(payment.buyerId, requesterId, isAdmin)

        if (expectedPaymentKey != null && expectedAmount != null) {
            payment.verifyConfirmRequest(expectedPaymentKey, expectedAmount)
        }

        val beforeStatus = payment.status

        // 결제 수단별 전략(계좌 출금 또는 카드 한도 선점) 실행
        resolveProcessor(payment.method).reserve(payment)

        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        return savedPayment
    }

    @Transactional
    fun completeApproval(orderId: String, pgApprovalNumber: String? = null): Payment {
        val payment = paymentRepository.findByOrderIdWithLock(orderId)
            ?: throw PaymentNotFoundException(orderId)

        val beforeStatus = payment.status

        payment.approve(pgApprovalNumber)
        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        eventPublisher.publishEvent(
            PaymentCompletedEvent(
                paymentId = savedPayment.id!!,
                orderId = savedPayment.orderId,
                buyerId = savedPayment.buyerId,
                amount = savedPayment.amount
            )
        )

        return savedPayment
    }

    @Transactional
    fun failApproval(orderId: String): Payment {
        val payment = paymentRepository.findByOrderIdWithLock(orderId)
            ?: throw PaymentNotFoundException(orderId)

        val beforeStatus = payment.status

        // 결제 수단별 보상 처리(계좌 환불 또는 카드 한도 복원) 및 FAILED 전이
        resolveProcessor(payment.method).releaseOnApprovalFail(payment)

        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        return savedPayment
    }

    @Transactional
    fun prepareCancel(
        orderId: String,
        requesterId: Long? = null,
        isAdmin: Boolean = false,
        cancelAmount: Long? = null,
        cancelReason: String? = null
    ): Payment {
        val payment = paymentRepository.findByOrderIdWithLock(orderId)
            ?: throw PaymentNotFoundException(orderId)

        validatePaymentOwnership(payment.buyerId, requesterId, isAdmin)

        val beforeStatus = payment.status
        payment.prepareCancel(cancelAmount = cancelAmount, cancelReason = cancelReason)

        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        return savedPayment
    }

    @Transactional
    fun completeCancel(orderId: String): Payment {
        val payment = paymentRepository.findByOrderIdWithLock(orderId)
            ?: throw PaymentNotFoundException(orderId)

        val beforeStatus = payment.status

        val refundedAmount = payment.completeCancel()
        resolveProcessor(payment.method).refundOnCancel(payment, refundedAmount)

        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        eventPublisher.publishEvent(
            PaymentCanceledEvent(
                paymentId = savedPayment.id!!,
                orderId = savedPayment.orderId,
                buyerId = savedPayment.buyerId,
                amount = refundedAmount
            )
        )

        return savedPayment
    }

    @Transactional
    fun failCancel(orderId: String): Payment {
        val payment = paymentRepository.findByOrderIdWithLock(orderId)
            ?: throw PaymentNotFoundException(orderId)

        val beforeStatus = payment.status
        payment.failCancel()

        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        return savedPayment
    }

    @Transactional
    fun requestPayment(
        orderId: String,
        buyerId: Long,
        amount: Long,
        orderName: String = "일반 결제",
        method: PaymentMethod = PaymentMethod.ACCOUNT,
        cardId: Long? = null,
        installmentMonths: Int = 0
    ): Payment {
        val newPayment = Payment(
            id = snowflakeIdGenerator.nextId(),
            orderId = orderId,
            buyerId = buyerId,
            amount = amount,
            orderName = orderName,
            method = method,
            cardId = cardId,
            installmentMonths = installmentMonths
        )
        return paymentRepository.save(newPayment)
    }

    @Transactional(readOnly = true)
    fun getPaymentByKey(
        paymentKey: String,
        requesterId: Long,
        isAdmin: Boolean
    ): Payment {
        val payment = paymentRepository.findByPaymentKey(paymentKey)
            ?: throw PaymentNotFoundException(paymentKey)
        validatePaymentOwnership(payment.buyerId, requesterId, isAdmin)
        return payment
    }

    @Transactional(readOnly = true)
    fun getCardBillingKey(cardId: Long): String {
        val card = cardRepository.findById(cardId)
            ?: throw CardNotFoundException(cardId)
        return card.billingKey
    }

    private fun resolveProcessor(method: PaymentMethod): PaymentMethodProcessor {
        return processorByMethod[method]
            ?: throw IllegalStateException("지원하지 않는 결제 수단입니다. (method: $method)")
    }

    private fun validatePaymentOwnership(buyerId: Long, requesterId: Long?, isAdmin: Boolean) {
        if (requesterId != null && !isAdmin && buyerId != requesterId) {
            throw BusinessException(ErrorCode.ACCESS_DENIED)
        }
    }
}
