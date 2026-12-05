package com.bank.system.api.application

import com.bank.system.common.util.SnowflakeIdGenerator
import com.bank.system.domain.account.Account
import com.bank.system.domain.account.AccountRepository
import com.bank.system.domain.account.AccountStatus
import com.bank.system.domain.account.AccountTransactionRepository
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentHistoryRepository
import com.bank.system.domain.payment.PaymentRepository
import com.bank.system.domain.payment.PaymentService
import com.bank.system.domain.payment.PaymentStatus
import com.bank.system.domain.payment.PgPort
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.context.ApplicationEventPublisher

class PaymentTransactionServiceTest {

    private val paymentService = mockk<PaymentService>(relaxed = true)
    private val paymentRepository = mockk<PaymentRepository>(relaxed = true)
    private val paymentHistoryRepository = mockk<PaymentHistoryRepository>(relaxed = true)
    private val accountRepository = mockk<AccountRepository>(relaxed = true)
    private val accountTransactionRepository = mockk<AccountTransactionRepository>(relaxed = true)
    private val pgPort = mockk<PgPort>(relaxed = true)
    private val eventPublisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val snowflakeIdGenerator = mockk<SnowflakeIdGenerator>(relaxed = true)

    private val service = PaymentTransactionService(
        paymentService = paymentService,
        paymentRepository = paymentRepository,
        paymentHistoryRepository = paymentHistoryRepository,
        accountRepository = accountRepository,
        accountTransactionRepository = accountTransactionRepository,
        pgPort = pgPort,
        eventPublisher = eventPublisher,
        snowflakeIdGenerator = snowflakeIdGenerator
    )

    @Test
    @DisplayName("승인 준비 시 대표 계좌에 비관적 락을 획득해 출금하고 Payment.accountId를 영속화한다")
    fun prepareApprovalLocksAccountAndPersistsAccountId() {
        val orderId = "ORD-ACC-001"
        val payment = Payment(id = 1L, orderId = orderId, buyerId = 1004L, amount = 30000L, status = PaymentStatus.PENDING)
        val primaryAccount = Account(id = 10L, ownerId = 1004L, accountNumber = "3520000000010", balance = 100000L, status = AccountStatus.ACTIVE, isPrimary = true)

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { accountRepository.findPrimaryByOwnerId(1004L) } returns primaryAccount
        every { accountRepository.findByIdWithLock(10L) } returns primaryAccount
        every { paymentRepository.save(any()) } answers { firstArg() }

        val prepared = service.prepareApproval(orderId, requesterId = 1004L, isAdmin = false)

        assertEquals(PaymentStatus.APPROVING, prepared.status)
        assertEquals(10L, prepared.accountId)
        assertEquals(70000L, primaryAccount.balance)
        verify(exactly = 1) { accountRepository.findByIdWithLock(10L) }
    }

    @Test
    @DisplayName("승인 준비 후 대표 계좌가 변경되어도 failApproval은 원래 출금된 accountId 계좌로 정확히 환불한다")
    fun failApprovalRefundsOriginalWithdrawnAccountEvenAfterPrimaryChange() {
        val orderId = "ORD-ACC-002"
        val payment = Payment(id = 2L, orderId = orderId, buyerId = 1004L, amount = 30000L, status = PaymentStatus.APPROVING, accountId = 10L)
        val originalAccount = Account(id = 10L, ownerId = 1004L, accountNumber = "3520000000010", balance = 70000L, status = AccountStatus.ACTIVE, isPrimary = false)

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { accountRepository.findByIdWithLock(10L) } returns originalAccount
        every { paymentRepository.save(any()) } answers { firstArg() }

        val failed = service.failApproval(orderId)

        assertEquals(PaymentStatus.FAILED, failed.status)
        assertEquals(100000L, originalAccount.balance)
        verify(exactly = 1) { accountRepository.findByIdWithLock(10L) }
        verify(exactly = 0) { accountRepository.findPrimaryByOwnerId(any()) }
    }

    @Test
    @DisplayName("결제 완료 후 대표 계좌가 변경되어도 cancelPayment은 원래 출금된 accountId 계좌로 정확히 환불한다")
    fun cancelPaymentRefundsOriginalWithdrawnAccountEvenAfterPrimaryChange() {
        val orderId = "ORD-ACC-003"
        val payment = Payment(id = 3L, orderId = orderId, buyerId = 1004L, amount = 25000L, status = PaymentStatus.SUCCESS, accountId = 10L)
        val originalAccount = Account(id = 10L, ownerId = 1004L, accountNumber = "3520000000010", balance = 75000L, status = AccountStatus.ACTIVE, isPrimary = false)

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { accountRepository.findByIdWithLock(10L) } returns originalAccount
        every { pgPort.cancel(orderId, 25000L) } returns true
        every { paymentRepository.save(any()) } answers { firstArg() }

        val canceled = service.cancelPayment(orderId, requesterId = 1004L, isAdmin = false)

        assertEquals(PaymentStatus.CANCELLED, canceled.status)
        assertEquals(100000L, originalAccount.balance)
        verify(exactly = 1) { accountRepository.findByIdWithLock(10L) }
        verify(exactly = 0) { accountRepository.findPrimaryByOwnerId(any()) }
    }
}
