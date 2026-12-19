package com.bank.system.api.application.strategy

import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentMethod

interface PaymentMethodProcessor {
    val supportedMethod: PaymentMethod

    /**
     * 승인 준비(PENDING -> APPROVING) 단계에서 결제 수단 자원(계좌 잔액 또는 카드 한도)을 선점합니다.
     */
    fun reserve(payment: Payment)

    /**
     * PG 승인 실패 시 선점한 결제 수단 자원을 원복하고 결제를 FAILED 처리합니다.
     */
    fun releaseOnApprovalFail(payment: Payment)

    /**
     * PG 취소 완료 시 실제 취소 금액만큼 계좌 환불 또는 카드 한도 복원을 수행합니다.
     */
    fun refundOnCancel(payment: Payment, refundedAmount: Long)
}
