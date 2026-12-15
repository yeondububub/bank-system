package com.bank.system.domain.payment

import com.bank.system.domain.exception.InvalidCancelAmountException
import com.bank.system.domain.exception.PaymentAmountMismatchException
import com.bank.system.domain.exception.PaymentKeyMismatchException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PaymentTest {

    @Test
    fun `결제 금액이 0 이하이면 생성할 수 없다`() {
        val exception = assertThrows<IllegalArgumentException> {
            Payment(orderId = "ORD-1", buyerId = 1L, amount = 0L)
        }

        assertThat(exception.message).contains("0보다 커야 합니다")
    }

    @Test
    fun `결제 승인 준비 시 상태가 APPROVING으로 변경된다`() {
        val payment = Payment(orderId = "ORD-1", buyerId = 1L, amount = 1000L)
        payment.prepareApproval()
        assertThat(payment.status).isEqualTo(PaymentStatus.APPROVING)
    }

    @Test
    fun `결제 승인 완료 시 상태가 SUCCESS로 변경된다`() {
        val payment = Payment(orderId = "ORD-1", buyerId = 1L, amount = 1000L)
        payment.prepareApproval()
        payment.approve()
        assertThat(payment.status).isEqualTo(PaymentStatus.SUCCESS)
    }

    @Test
    fun `이미 완료된 결제는 다시 승인할 수 없다`() {
        val payment = Payment(orderId = "ORD-1", buyerId = 1L, amount = 1000L).apply {
            prepareApproval()
            approve()
        }

        assertThrows<IllegalStateException> {
            payment.approve()
        }
    }

    @Test
    fun `완료된 결제는 취소 준비 후 취소 완료 상태로 전이된다`() {
        val payment = Payment(orderId = "ORD-2", buyerId = 1L, amount = 5000L).apply {
            prepareApproval()
            approve()
        }

        payment.prepareCancel()
        assertThat(payment.status).isEqualTo(PaymentStatus.CANCELLING)

        payment.completeCancel()
        assertThat(payment.status).isEqualTo(PaymentStatus.CANCELLED)
    }

    @Test
    fun `취소 중 상태의 결제는 취소 실패 시 SUCCESS 상태로 원복된다`() {
        val payment = Payment(orderId = "ORD-3", buyerId = 1L, amount = 5000L).apply {
            prepareApproval()
            approve()
            prepareCancel()
        }

        payment.failCancel()
        assertThat(payment.status).isEqualTo(PaymentStatus.SUCCESS)
    }

    @Test
    fun `완료되지 않은 결제는 취소 준비를 할 수 없다`() {
        val payment = Payment(orderId = "ORD-4", buyerId = 1L, amount = 5000L)

        assertThrows<IllegalStateException> {
            payment.prepareCancel()
        }
    }

    @Test
    fun `결제 생성 시 paymentKey가 자동 발급되고 승인 완료 시 approvedAt이 기록된다`() {
        val payment = Payment(orderId = "ORD-5", buyerId = 1L, amount = 10000L, orderName = "토스 티셔츠 외 1건")

        assertThat(payment.paymentKey).startsWith("pay_")
        assertThat(payment.approvedAt).isNull()

        payment.prepareApproval()
        payment.approve()

        assertThat(payment.approvedAt).isNotNull()
    }

    @Test
    fun `confirm 요청 검증 시 paymentKey 또는 금액이 위변조되면 예외가 발생한다`() {
        val payment = Payment(orderId = "ORD-6", buyerId = 1L, amount = 50000L, paymentKey = "pay_valid_key")

        // 정상 검증 통과
        payment.verifyConfirmRequest("pay_valid_key", 50000L)

        // paymentKey 불일치
        assertThrows<PaymentKeyMismatchException> {
            payment.verifyConfirmRequest("pay_tampered_key", 50000L)
        }

        // 금액 위변조
        assertThrows<PaymentAmountMismatchException> {
            payment.verifyConfirmRequest("pay_valid_key", 1000L)
        }
    }

    @Test
    fun `부분 취소 시 balanceAmount가 차감되고 PARTIAL_CANCELLED를 거쳐 전액 소진 시 CANCELLED가 된다`() {
        val payment = Payment(orderId = "ORD-PARTIAL-1", buyerId = 1L, amount = 50000L).apply {
            prepareApproval()
            approve()
        }

        // 1차 부분 취소 (20,000원)
        val firstTarget = payment.prepareCancel(cancelAmount = 20000L, cancelReason = "부분 반품")
        assertThat(firstTarget).isEqualTo(20000L)
        assertThat(payment.status).isEqualTo(PaymentStatus.CANCELLING)

        val firstRefunded = payment.completeCancel()
        assertThat(firstRefunded).isEqualTo(20000L)
        assertThat(payment.balanceAmount).isEqualTo(30000L)
        assertThat(payment.status).isEqualTo(PaymentStatus.PARTIAL_CANCELLED)

        // 2차 부분 취소 중 실패 시 PARTIAL_CANCELLED로 원복
        payment.prepareCancel(cancelAmount = 10000L, cancelReason = "추가 반품")
        payment.failCancel()
        assertThat(payment.status).isEqualTo(PaymentStatus.PARTIAL_CANCELLED)
        assertThat(payment.balanceAmount).isEqualTo(30000L)

        // 잔여 전액 취소 (cancelAmount 생략 -> 30,000원)
        val finalTarget = payment.prepareCancel(cancelReason = "잔여 전액 취소")
        assertThat(finalTarget).isEqualTo(30000L)
        payment.completeCancel()
        assertThat(payment.balanceAmount).isEqualTo(0L)
        assertThat(payment.status).isEqualTo(PaymentStatus.CANCELLED)
    }

    @Test
    fun `취소 금액이 0 이하이거나 잔여 금액을 초과하면 InvalidCancelAmountException이 발생한다`() {
        val payment = Payment(orderId = "ORD-PARTIAL-2", buyerId = 1L, amount = 10000L).apply {
            prepareApproval()
            approve()
        }

        assertThrows<InvalidCancelAmountException> {
            payment.prepareCancel(cancelAmount = 0L)
        }
        assertThrows<InvalidCancelAmountException> {
            payment.prepareCancel(cancelAmount = 15000L)
        }
    }
}