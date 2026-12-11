package com.bank.system.api.scheduler

import com.bank.system.api.application.PaymentFacade
import com.bank.system.domain.payment.*
import io.mockk.*
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class ReconciliationSchedulerTest {

    private val paymentRepository = mockk<PaymentRepository>()
    private val paymentFacade = mockk<PaymentFacade>()
    private val pgPort = mockk<PgPort>()

    private val reconciliationScheduler = ReconciliationScheduler(
        paymentRepository = paymentRepository,
        paymentFacade = paymentFacade,
        pgPort = pgPort
    )

    @Test
    @DisplayName("APPROVING 상태인 결제가 있고 updatedAt이 10초 이상 지난 경우, PG사 상태가 SUCCESS이면 completeApproval을 호출한다")
    fun testReconcileSuccess() {
        val orderId = "ORD-REC-001"
        val stuckPayment = Payment(
            id = 1L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 5000L,
            status = PaymentStatus.APPROVING,
            createdAt = LocalDateTime.now().minusSeconds(15),
            updatedAt = LocalDateTime.now().minusSeconds(15)
        )

        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any())
        } returns listOf(stuckPayment)
        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.CANCELLING, any())
        } returns emptyList()
        every { pgPort.queryStatus(orderId) } returns PgStatusResponse(PgTransactionStatus.SUCCESS, "TX-123")
        every { paymentFacade.completeApproval(orderId) } returns stuckPayment

        reconciliationScheduler.reconcilePayments()

        verify(exactly = 1) { paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any()) }
        verify(exactly = 1) { pgPort.queryStatus(orderId) }
        verify(exactly = 1) { paymentFacade.completeApproval(orderId) }
        verify(exactly = 0) { paymentFacade.failApproval(any()) }
    }

    @Test
    @DisplayName("APPROVING 상태인 결제가 있고 updatedAt이 10초 이상 지난 경우, PG사 상태가 FAILED이면 failApproval을 호출한다")
    fun testReconcileFailure() {
        val orderId = "ORD-REC-002"
        val stuckPayment = Payment(
            id = 2L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 5000L,
            status = PaymentStatus.APPROVING,
            createdAt = LocalDateTime.now().minusSeconds(15),
            updatedAt = LocalDateTime.now().minusSeconds(15)
        )

        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any())
        } returns listOf(stuckPayment)
        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.CANCELLING, any())
        } returns emptyList()
        every { pgPort.queryStatus(orderId) } returns PgStatusResponse(PgTransactionStatus.FAILED, null)
        every { paymentFacade.failApproval(orderId) } returns stuckPayment

        reconciliationScheduler.reconcilePayments()

        verify(exactly = 1) { paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any()) }
        verify(exactly = 1) { pgPort.queryStatus(orderId) }
        verify(exactly = 1) { paymentFacade.failApproval(orderId) }
        verify(exactly = 0) { paymentFacade.completeApproval(any()) }
    }

    @Test
    @DisplayName("10초 이상 경과한 APPROVING/CANCELLING 결제가 없으면 PG 조회 및 대사를 수행하지 않는다")
    fun testReconcileSkipsWhenNoStuckPayments() {
        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any())
        } returns emptyList()
        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.CANCELLING, any())
        } returns emptyList()

        reconciliationScheduler.reconcilePayments()

        verify(exactly = 1) { paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any()) }
        verify(exactly = 1) { paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.CANCELLING, any()) }
        verify(exactly = 0) { pgPort.queryStatus(any()) }
        verify(exactly = 0) { paymentFacade.completeApproval(any()) }
        verify(exactly = 0) { paymentFacade.failApproval(any()) }
        verify(exactly = 0) { paymentFacade.completeCancel(any()) }
        verify(exactly = 0) { paymentFacade.failCancel(any()) }
    }

    @Test
    @DisplayName("CANCELLING 상태에서 멈춘 결제의 PG 상태가 CANCELLED이면 completeCancel을 호출한다")
    fun testReconcileCancellingSuccess() {
        val orderId = "ORD-REC-003"
        val stuckCancel = Payment(
            id = 3L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 5000L,
            status = PaymentStatus.CANCELLING,
            createdAt = LocalDateTime.now().minusSeconds(20),
            updatedAt = LocalDateTime.now().minusSeconds(15)
        )

        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any())
        } returns emptyList()
        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.CANCELLING, any())
        } returns listOf(stuckCancel)
        every { pgPort.queryStatus(orderId) } returns PgStatusResponse(PgTransactionStatus.CANCELLED, "TX-456")
        every { paymentFacade.completeCancel(orderId) } returns stuckCancel

        reconciliationScheduler.reconcilePayments()

        verify(exactly = 1) { pgPort.queryStatus(orderId) }
        verify(exactly = 1) { paymentFacade.completeCancel(orderId) }
        verify(exactly = 0) { paymentFacade.failCancel(any()) }
    }

    @Test
    @DisplayName("CANCELLING 상태에서 멈춘 결제의 PG 상태가 여전히 SUCCESS이면 failCancel을 호출해 원복한다")
    fun testReconcileCancellingRevertToSuccess() {
        val orderId = "ORD-REC-004"
        val stuckCancel = Payment(
            id = 4L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 5000L,
            status = PaymentStatus.CANCELLING,
            createdAt = LocalDateTime.now().minusSeconds(20),
            updatedAt = LocalDateTime.now().minusSeconds(15)
        )

        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, any())
        } returns emptyList()
        every {
            paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.CANCELLING, any())
        } returns listOf(stuckCancel)
        every { pgPort.queryStatus(orderId) } returns PgStatusResponse(PgTransactionStatus.SUCCESS, "TX-789")
        every { paymentFacade.failCancel(orderId) } returns stuckCancel

        reconciliationScheduler.reconcilePayments()

        verify(exactly = 1) { pgPort.queryStatus(orderId) }
        verify(exactly = 1) { paymentFacade.failCancel(orderId) }
        verify(exactly = 0) { paymentFacade.completeCancel(any()) }
    }
}
