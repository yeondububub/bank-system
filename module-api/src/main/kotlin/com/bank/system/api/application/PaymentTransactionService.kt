package com.bank.system.api.application

import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import com.bank.system.common.util.SnowflakeIdGenerator
import com.bank.system.domain.account.AccountRepository
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentHistory
import com.bank.system.domain.payment.PaymentHistoryRepository
import com.bank.system.domain.payment.PaymentMethod
import com.bank.system.domain.payment.PaymentRepository
import com.bank.system.domain.payment.PaymentService
import com.bank.system.domain.event.PaymentCompletedEvent
import com.bank.system.domain.event.PaymentCanceledEvent
import com.bank.system.domain.exception.PaymentNotFoundException
import com.bank.system.domain.account.AccountTransaction
import com.bank.system.domain.account.AccountTransactionRepository
import com.bank.system.domain.account.TransactionType
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PaymentTransactionService(
    private val paymentService: PaymentService,
    private val paymentRepository: PaymentRepository,
    private val paymentHistoryRepository: PaymentHistoryRepository,
    private val accountRepository: AccountRepository,
    private val accountTransactionRepository: AccountTransactionRepository,
    private val eventPublisher: ApplicationEventPublisher,
    private val snowflakeIdGenerator: SnowflakeIdGenerator
) {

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

        val candidateAccount = accountRepository.findPrimaryByOwnerId(payment.buyerId)
            ?: accountRepository.findAllByOwnerId(payment.buyerId).firstOrNull()
            ?: throw IllegalArgumentException("계좌 정보를 찾을 수 없습니다. (buyerId: ${payment.buyerId})")

        val accountId = requireNotNull(candidateAccount.id) { "계좌 ID가 존재하지 않습니다." }
        // 동일 사용자의 서로 다른 주문이 동시에 출금할 때 잔액 갱신 유실 방지를 위해 계좌 행 비관적 락 획득
        val account = accountRepository.findByIdWithLock(accountId) ?: candidateAccount

        // 잔액 차감 및 승인 대기 상태로 변경 (실제 출금된 계좌 ID 영속화)
        account.withdraw(payment.amount)
        payment.prepareApproval(accountId)

        accountRepository.save(account)
        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        // 계좌 거래 내역 기록 (PAYMENT)
        accountTransactionRepository.save(
            AccountTransaction(
                accountNumber = account.accountNumber,
                type = TransactionType.PAYMENT,
                amount = payment.amount,
                balanceAfter = account.balance,
                memo = "결제 승인 요청 (${payment.orderId})"
            )
        )

        return savedPayment
    }

    @Transactional
    fun completeApproval(orderId: String): Payment {
        val payment = paymentRepository.findByOrderIdWithLock(orderId)
            ?: throw PaymentNotFoundException(orderId)

        val beforeStatus = payment.status

        payment.approve()
        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        // 결제 완료 이벤트 발행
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

        val account = resolveAccountForRefundWithLock(payment)

        // 선출금 금액 입금(환불) 및 FAILED 처리
        account.deposit(payment.amount)
        payment.fail()

        accountRepository.save(account)
        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        // 계좌 거래 내역 기록 (REFUND)
        accountTransactionRepository.save(
            AccountTransaction(
                accountNumber = account.accountNumber,
                type = TransactionType.REFUND,
                amount = payment.amount,
                balanceAfter = account.balance,
                memo = "결제 승인 실패 환불 (${payment.orderId})"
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
        val account = resolveAccountForRefundWithLock(payment)

        // 1. 내부 DB 상태 변경 (CANCELLING -> PARTIAL_CANCELLED 또는 CANCELLED) 및 취소 금액 환불
        val refundedAmount = payment.completeCancel()
        account.deposit(refundedAmount)

        accountRepository.save(account)
        val savedPayment = paymentRepository.save(payment)

        paymentHistoryRepository.save(
            PaymentHistory(
                paymentId = savedPayment.id!!,
                fromStatus = beforeStatus,
                toStatus = savedPayment.status
            )
        )

        // 2. 계좌 거래 내역 기록 (REFUND)
        val reasonSuffix = savedPayment.lastCancelReason?.takeIf { it.isNotBlank() }?.let { " - $it" } ?: ""
        accountTransactionRepository.save(
            AccountTransaction(
                accountNumber = account.accountNumber,
                type = TransactionType.REFUND,
                amount = refundedAmount,
                balanceAfter = account.balance,
                memo = "결제 취소 환불 (${payment.orderId})$reasonSuffix"
            )
        )

        // 3. 결제 취소 이벤트 발행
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
        method: PaymentMethod = PaymentMethod.ACCOUNT
    ): Payment {
        val newPayment = Payment(
            id = snowflakeIdGenerator.nextId(),
            orderId = orderId,
            buyerId = buyerId,
            amount = amount,
            orderName = orderName,
            method = method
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

    private fun resolveAccountForRefundWithLock(payment: Payment): com.bank.system.domain.account.Account {
        val withdrawnAccountId = payment.accountId
        if (withdrawnAccountId != null) {
            return accountRepository.findByIdWithLock(withdrawnAccountId)
                ?: throw IllegalArgumentException("출금 계좌 정보를 찾을 수 없습니다. (accountId: $withdrawnAccountId)")
        }

        val fallbackAccount = accountRepository.findPrimaryByOwnerId(payment.buyerId)
            ?: accountRepository.findAllByOwnerId(payment.buyerId).firstOrNull()
            ?: throw IllegalArgumentException("계좌 정보를 찾을 수 없습니다. (buyerId: ${payment.buyerId})")
        val fallbackId = fallbackAccount.id
        return if (fallbackId != null) {
            accountRepository.findByIdWithLock(fallbackId) ?: fallbackAccount
        } else {
            fallbackAccount
        }
    }

    private fun validatePaymentOwnership(buyerId: Long, requesterId: Long?, isAdmin: Boolean) {
        if (requesterId != null && !isAdmin && buyerId != requesterId) {
            throw BusinessException(ErrorCode.ACCESS_DENIED)
        }
    }
}
