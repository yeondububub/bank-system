package com.bank.system.api.dto

import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentMethod
import com.bank.system.domain.payment.PaymentStatus
import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import java.time.LocalDateTime

data class PaymentRequest(
    @field:NotBlank(message = "주문 번호(orderId)는 필수입니다.")
    val orderId: String,

    @field:Min(value = 1, message = "구매자 ID는 1 이상이여야 한다.")
    val buyerId: Long,

    @field:Min(value = 100, message = "최소 결제 금액은 100원 입니다.")
    val amount: Long,

    val orderName: String = "일반 결제",

    val method: PaymentMethod = PaymentMethod.ACCOUNT,

    val fromAccountId: Long? = null,

    val cardId: Long? = null,

    @field:Min(value = 0, message = "할부 개월 수는 0 이상이어야 합니다.")
    @field:Max(value = 12, message = "할부 개월 수는 최대 12개월까지 가능합니다.")
    val installmentMonths: Int = 0
)

data class PaymentConfirmRequest(
    @field:NotBlank(message = "paymentKey는 필수입니다.")
    val paymentKey: String,

    @field:NotBlank(message = "주문 번호(orderId)는 필수입니다.")
    val orderId: String,

    @field:Min(value = 100, message = "최소 결제 금액은 100원 입니다.")
    val amount: Long
)

data class PaymentCancelRequest(
    val cancelAmount: Long? = null,
    val cancelReason: String? = null
)

data class PaymentResponse(
    @JsonSerialize(using = ToStringSerializer::class)
    val paymentId: Long,
    val paymentKey: String,
    val orderId: String,
    val orderName: String,
    val method: PaymentMethod,
    @JsonSerialize(using = ToStringSerializer::class)
    val cardId: Long?,
    val installmentMonths: Int,
    val pgApprovalNumber: String?,
    val amount: Long,
    val balanceAmount: Long,
    val status: PaymentStatus,
    val requestedAt: LocalDateTime,
    val approvedAt: LocalDateTime?
) {
    companion object {
        fun from(payment: Payment): PaymentResponse {
            return PaymentResponse(
                paymentId = payment.id!!,
                paymentKey = payment.paymentKey,
                orderId = payment.orderId,
                orderName = payment.orderName,
                method = payment.method,
                cardId = payment.cardId,
                installmentMonths = payment.installmentMonths,
                pgApprovalNumber = payment.pgApprovalNumber,
                amount = payment.amount,
                balanceAmount = payment.balanceAmount,
                status = payment.status,
                requestedAt = payment.createdAt,
                approvedAt = payment.approvedAt
            )
        }
    }
}