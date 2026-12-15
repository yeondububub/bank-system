package com.bank.system.api.application

import com.bank.system.domain.exception.PgCancelException
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentStatus
import com.bank.system.domain.payment.PgPort
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PaymentFacadeTest {

    private val paymentTransactionService = mockk<PaymentTransactionService>()
    private val pgPort = mockk<PgPort>()

    private val paymentFacade = PaymentFacade(
        paymentTransactionService = paymentTransactionService,
        pgPort = pgPort
    )

    @Test
    @DisplayName("2단계 취소 흐름: prepareCancel -> pgPort.cancel 성공 -> completeCancel 순으로 실행된다")
    fun cancelPaymentTwoStepSuccess() {
        val orderId = "ORD-CANCEL-001"
        val cancelling = Payment(id = 1L, orderId = orderId, buyerId = 1004L, amount = 10000L, status = PaymentStatus.CANCELLING)
        val cancelled = Payment(id = 1L, orderId = orderId, buyerId = 1004L, amount = 10000L, status = PaymentStatus.CANCELLED)

        every { paymentTransactionService.prepareCancel(orderId, 1004L, false, null, null) } returns cancelling
        every { pgPort.cancel(orderId, 10000L) } returns true
        every { paymentTransactionService.completeCancel(orderId) } returns cancelled

        val result = paymentFacade.cancelPayment(orderId, requesterId = 1004L, isAdmin = false)

        assertEquals(PaymentStatus.CANCELLED, result.status)
        verify(exactly = 1) { paymentTransactionService.prepareCancel(orderId, 1004L, false, null, null) }
        verify(exactly = 1) { pgPort.cancel(orderId, 10000L) }
        verify(exactly = 1) { paymentTransactionService.completeCancel(orderId) }
        verify(exactly = 0) { paymentTransactionService.failCancel(any()) }
    }

    @Test
    @DisplayName("부분 취소 요청 시 pendingCancelAmount 금액만 PG 취소로 전달된다")
    fun partialCancelPassesPartialAmountToPg() {
        val orderId = "ORD-PARTIAL-001"
        val cancelling = Payment(
            id = 4L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50000L,
            balanceAmount = 50000L,
            pendingCancelAmount = 15000L,
            status = PaymentStatus.CANCELLING
        )
        val partialCancelled = Payment(
            id = 4L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50000L,
            balanceAmount = 35000L,
            status = PaymentStatus.PARTIAL_CANCELLED
        )

        every { paymentTransactionService.prepareCancel(orderId, 1004L, false, 15000L, "부분 취소") } returns cancelling
        every { pgPort.cancel(orderId, 15000L) } returns true
        every { paymentTransactionService.completeCancel(orderId) } returns partialCancelled

        val result = paymentFacade.cancelPayment(
            orderId = orderId,
            requesterId = 1004L,
            isAdmin = false,
            cancelAmount = 15000L,
            cancelReason = "부분 취소"
        )

        assertEquals(PaymentStatus.PARTIAL_CANCELLED, result.status)
        assertEquals(35000L, result.balanceAmount)
        verify(exactly = 1) { pgPort.cancel(orderId, 15000L) }
    }

    @Test
    @DisplayName("PG 취소가 false를 반환하면 failCancel로 원복하고 PgCancelException을 던진다")
    fun cancelPaymentRevertsWhenPgReturnsFalse() {
        val orderId = "ORD-CANCEL-002"
        val cancelling = Payment(id = 2L, orderId = orderId, buyerId = 1004L, amount = 10000L, status = PaymentStatus.CANCELLING)
        val reverted = Payment(id = 2L, orderId = orderId, buyerId = 1004L, amount = 10000L, status = PaymentStatus.SUCCESS)

        every { paymentTransactionService.prepareCancel(orderId, 1004L, false, null, null) } returns cancelling
        every { pgPort.cancel(orderId, 10000L) } returns false
        every { paymentTransactionService.failCancel(orderId) } returns reverted

        assertThrows<PgCancelException> {
            paymentFacade.cancelPayment(orderId, requesterId = 1004L, isAdmin = false)
        }

        verify(exactly = 1) { paymentTransactionService.failCancel(orderId) }
        verify(exactly = 0) { paymentTransactionService.completeCancel(any()) }
    }

    @Test
    @DisplayName("PG 취소 호출 중 예외가 발생하면 failCancel로 원복하고 PgCancelException을 던진다")
    fun cancelPaymentRevertsWhenPgThrowsException() {
        val orderId = "ORD-CANCEL-003"
        val cancelling = Payment(id = 3L, orderId = orderId, buyerId = 1004L, amount = 10000L, status = PaymentStatus.CANCELLING)
        val reverted = Payment(id = 3L, orderId = orderId, buyerId = 1004L, amount = 10000L, status = PaymentStatus.SUCCESS)

        every { paymentTransactionService.prepareCancel(orderId, 1004L, false, null, null) } returns cancelling
        every { pgPort.cancel(orderId, 10000L) } throws RuntimeException("PG timeout")
        every { paymentTransactionService.failCancel(orderId) } returns reverted

        assertThrows<PgCancelException> {
            paymentFacade.cancelPayment(orderId, requesterId = 1004L, isAdmin = false)
        }

        verify(exactly = 1) { paymentTransactionService.failCancel(orderId) }
        verify(exactly = 0) { paymentTransactionService.completeCancel(any()) }
    }
}
