package com.bank.system.api.application

import com.bank.system.common.DistributedLock
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentMethod
import com.bank.system.domain.payment.PgPort
import com.bank.system.domain.exception.PgApprovalException
import com.bank.system.domain.exception.PgCancelException
import org.springframework.stereotype.Service

@Service
class PaymentFacade(
    private val paymentTransactionService: PaymentTransactionService,
    private val pgPort: PgPort
) {

    @DistributedLock(prefix = "ORDER", key = "#orderId")
    fun approvePayment(
        orderId: String,
        requesterId: Long? = null,
        isAdmin: Boolean = false
    ): Payment {
        return executeApprovalFlow(
            orderId = orderId,
            requesterId = requesterId,
            isAdmin = isAdmin,
            expectedPaymentKey = null,
            expectedAmount = null
        )
    }

    @DistributedLock(prefix = "ORDER", key = "#orderId")
    fun confirmPayment(
        paymentKey: String,
        orderId: String,
        amount: Long,
        requesterId: Long? = null,
        isAdmin: Boolean = false
    ): Payment {
        return executeApprovalFlow(
            orderId = orderId,
            requesterId = requesterId,
            isAdmin = isAdmin,
            expectedPaymentKey = paymentKey,
            expectedAmount = amount
        )
    }

    private fun executeApprovalFlow(
        orderId: String,
        requesterId: Long?,
        isAdmin: Boolean,
        expectedPaymentKey: String?,
        expectedAmount: Long?
    ): Payment {
        // 1단계: 승인 준비 (소유권/금액 위변조 검증, 출금 및 상태 변경: PENDING -> APPROVING)
        val payment = paymentTransactionService.prepareApproval(
            orderId = orderId,
            requesterId = requesterId,
            isAdmin = isAdmin,
            expectedPaymentKey = expectedPaymentKey,
            expectedAmount = expectedAmount
        )

        // 2단계: 외부 PG사 결제 승인 요청 (트랜잭션 밖에서 실행)
        var pgApprovalNumber: String? = null
        val isSuccess = try {
            when (payment.method) {
                PaymentMethod.CARD -> {
                    val cardId = requireNotNull(payment.cardId) { "카드 결제에 카드 ID가 누락되었습니다." }
                    val billingKey = paymentTransactionService.getCardBillingKey(cardId)
                    val cardResult = pgPort.payCard(
                        orderId = orderId,
                        amount = payment.amount,
                        billingKey = billingKey,
                        installmentMonths = payment.installmentMonths
                    )
                    pgApprovalNumber = cardResult.approvalNumber
                    cardResult.success
                }
                PaymentMethod.ACCOUNT -> {
                    pgPort.pay(orderId, payment.amount)
                }
            }
        } catch (e: Exception) {
            // PG사 호출 에러 시 보상 트랜잭션 수행 (환불/한도 복원 및 FAILED 변경)
            paymentTransactionService.failApproval(orderId)
            throw PgApprovalException()
        }

        // 3단계: 최종 결과 반영 (성공 시 SUCCESS, 실패 시 보상 트랜잭션)
        return if (isSuccess) {
            paymentTransactionService.completeApproval(orderId, pgApprovalNumber)
        } else {
            paymentTransactionService.failApproval(orderId)
            throw PgApprovalException()
        }
    }

    fun prepareApproval(orderId: String): Payment {
        return paymentTransactionService.prepareApproval(orderId)
    }

    @DistributedLock(prefix = "ORDER", key = "#orderId")
    fun completeApproval(orderId: String): Payment {
        return paymentTransactionService.completeApproval(orderId)
    }

    @DistributedLock(prefix = "ORDER", key = "#orderId")
    fun failApproval(orderId: String): Payment {
        return paymentTransactionService.failApproval(orderId)
    }

    fun createPayment(
        orderId: String,
        buyerId: Long,
        amount: Long,
        orderName: String = "일반 결제",
        method: PaymentMethod = PaymentMethod.ACCOUNT,
        cardId: Long? = null,
        installmentMonths: Int = 0
    ): Payment {
        return paymentTransactionService.requestPayment(
            orderId = orderId,
            buyerId = buyerId,
            amount = amount,
            orderName = orderName,
            method = method,
            cardId = cardId,
            installmentMonths = installmentMonths
        )
    }

    fun getPaymentByKey(paymentKey: String, requesterId: Long, isAdmin: Boolean): Payment {
        return paymentTransactionService.getPaymentByKey(paymentKey, requesterId, isAdmin)
    }

    @DistributedLock(prefix = "ORDER", key = "#orderId")
    fun cancelPayment(
        orderId: String,
        requesterId: Long? = null,
        isAdmin: Boolean = false,
        cancelAmount: Long? = null,
        cancelReason: String? = null
    ): Payment {
        // 1단계: 취소 준비 (소유권/취소금액 검증 및 상태 변경: SUCCESS/PARTIAL_CANCELLED -> CANCELLING)
        val payment = paymentTransactionService.prepareCancel(
            orderId = orderId,
            requesterId = requesterId,
            isAdmin = isAdmin,
            cancelAmount = cancelAmount,
            cancelReason = cancelReason
        )
        val targetCancelAmount = payment.pendingCancelAmount ?: payment.balanceAmount

        // 2단계: 외부 PG사 결제 취소 요청 (트랜잭션 밖에서 실행)
        val isSuccess = try {
            pgPort.cancel(orderId, targetCancelAmount)
        } catch (e: Exception) {
            // PG사 호출 에러 시 원복 트랜잭션 수행 (CANCELLING -> 이전 상태)
            paymentTransactionService.failCancel(orderId)
            throw PgCancelException()
        }

        // 3단계: 최종 결과 반영 (성공 시 환불 및 CANCELLED/PARTIAL_CANCELLED, 실패 시 원복)
        return if (isSuccess) {
            paymentTransactionService.completeCancel(orderId)
        } else {
            paymentTransactionService.failCancel(orderId)
            throw PgCancelException()
        }
    }

    @DistributedLock(prefix = "ORDER", key = "#orderId")
    fun completeCancel(orderId: String): Payment {
        return paymentTransactionService.completeCancel(orderId)
    }

    @DistributedLock(prefix = "ORDER", key = "#orderId")
    fun failCancel(orderId: String): Payment {
        return paymentTransactionService.failCancel(orderId)
    }
}
