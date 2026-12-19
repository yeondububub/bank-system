package com.bank.system.domain.payment

import com.bank.system.domain.exception.InvalidCancelAmountException
import com.bank.system.domain.exception.PaymentAmountMismatchException
import com.bank.system.domain.exception.PaymentKeyMismatchException
import java.time.LocalDateTime
import java.util.UUID

class Payment(
    val id: Long? = null,
    val orderId: String,
    val buyerId: Long,
    val amount: Long,
    var status: PaymentStatus = PaymentStatus.PENDING,
    var accountId: Long? = null,
    var cardId: Long? = null,
    val paymentKey: String = generatePaymentKey(),
    val orderName: String = "일반 결제",
    val method: PaymentMethod = PaymentMethod.ACCOUNT,
    val installmentMonths: Int = 0,
    var pgApprovalNumber: String? = null,
    var balanceAmount: Long = amount,
    var pendingCancelAmount: Long? = null,
    var lastCancelReason: String? = null,
    var approvedAt: LocalDateTime? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    var updatedAt: LocalDateTime = LocalDateTime.now()
) {
    companion object {
        fun generatePaymentKey(): String {
            return "pay_" + UUID.randomUUID().toString().replace("-", "")
        }
    }

    init {
        require(amount > 0) { "결재 금액은 0보다 커야 합니다. (요청 금액: $amount)" }
        require(installmentMonths in 0..12) { "할부 개월 수는 0(일시불)에서 12개월 사이여야 합니다. (요청: $installmentMonths)" }
    }

    fun verifyConfirmRequest(paymentKey: String, amount: Long) {
        if (this.paymentKey != paymentKey) {
            throw PaymentKeyMismatchException()
        }
        if (this.amount != amount) {
            throw PaymentAmountMismatchException(expected = this.amount, actual = amount)
        }
    }

    fun prepareApproval(accountId: Long? = null, cardId: Long? = null) {
        check(this.status == PaymentStatus.PENDING) {
            "대기(PENDING) 상태의 결제만 승인 준비를 할 수 있습니다. (현재 상태: $status)"
        }
        if (accountId != null) {
            this.accountId = accountId
        }
        if (cardId != null) {
            this.cardId = cardId
        }
        this.status = PaymentStatus.APPROVING
        this.updatedAt = LocalDateTime.now()
    }

    fun approve(pgApprovalNumber: String? = null) {
        check(this.status == PaymentStatus.APPROVING) {
            "승인 중(APPROVING) 상태의 결제만 승인 완료할 수 있습니다. (현재 상태: $status)"
        }
        val now = LocalDateTime.now()
        this.status = PaymentStatus.SUCCESS
        if (pgApprovalNumber != null) {
            this.pgApprovalNumber = pgApprovalNumber
        }
        this.approvedAt = now
        this.updatedAt = now
    }

    fun fail() {
        check(this.status == PaymentStatus.PENDING || this.status == PaymentStatus.APPROVING) {
            "대기(PENDING) 또는 승인 중(APPROVING) 상태의 결제만 실패 처리할 수 있습니다. (현재 상태: $status)"
        }
        this.status = PaymentStatus.FAILED
        this.updatedAt = LocalDateTime.now()
    }

    fun prepareCancel(cancelAmount: Long? = null, cancelReason: String? = null): Long {
        check(this.status == PaymentStatus.SUCCESS || this.status == PaymentStatus.PARTIAL_CANCELLED) {
            "완료 또는 부분 취소된 결제만 취소 준비를 할 수 있습니다. (현재 상태: $status)"
        }
        val targetAmount = cancelAmount ?: this.balanceAmount
        if (targetAmount <= 0L || targetAmount > this.balanceAmount) {
            throw InvalidCancelAmountException(requestedAmount = targetAmount, balanceAmount = this.balanceAmount)
        }
        this.pendingCancelAmount = targetAmount
        this.lastCancelReason = cancelReason
        this.status = PaymentStatus.CANCELLING
        this.updatedAt = LocalDateTime.now()
        return targetAmount
    }

    fun completeCancel(): Long {
        check(this.status == PaymentStatus.CANCELLING) {
            "취소 중(CANCELLING) 상태의 결제만 취소 완료할 수 있습니다. (현재 상태: $status)"
        }
        val cancelledAmount = this.pendingCancelAmount ?: this.balanceAmount
        this.balanceAmount -= cancelledAmount
        this.pendingCancelAmount = null
        this.status = if (this.balanceAmount == 0L) PaymentStatus.CANCELLED else PaymentStatus.PARTIAL_CANCELLED
        this.updatedAt = LocalDateTime.now()
        return cancelledAmount
    }

    fun failCancel() {
        check(this.status == PaymentStatus.CANCELLING) {
            "취소 중(CANCELLING) 상태의 결제만 취소 실패(원복) 처리할 수 있습니다. (현재 상태: $status)"
        }
        this.pendingCancelAmount = null
        this.status = if (this.balanceAmount < this.amount) PaymentStatus.PARTIAL_CANCELLED else PaymentStatus.SUCCESS
        this.updatedAt = LocalDateTime.now()
    }
}
