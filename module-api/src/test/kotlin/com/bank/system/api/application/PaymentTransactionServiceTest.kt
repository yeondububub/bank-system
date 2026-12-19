package com.bank.system.api.application

import com.bank.system.api.application.strategy.AccountPaymentProcessor
import com.bank.system.api.application.strategy.CardPaymentProcessor
import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import com.bank.system.common.util.SnowflakeIdGenerator
import com.bank.system.domain.account.Account
import com.bank.system.domain.account.AccountRepository
import com.bank.system.domain.account.AccountStatus
import com.bank.system.domain.account.AccountTransactionRepository
import com.bank.system.domain.card.Card
import com.bank.system.domain.card.CardRepository
import com.bank.system.domain.exception.PaymentAmountMismatchException
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentHistoryRepository
import com.bank.system.domain.payment.PaymentMethod
import com.bank.system.domain.payment.PaymentRepository
import com.bank.system.domain.payment.PaymentStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.context.ApplicationEventPublisher

class PaymentTransactionServiceTest {

    private val paymentRepository = mockk<PaymentRepository>(relaxed = true)
    private val paymentHistoryRepository = mockk<PaymentHistoryRepository>(relaxed = true)
    private val accountRepository = mockk<AccountRepository>(relaxed = true)
    private val accountTransactionRepository = mockk<AccountTransactionRepository>(relaxed = true)
    private val cardRepository = mockk<CardRepository>(relaxed = true)
    private val eventPublisher = mockk<ApplicationEventPublisher>(relaxed = true)
    private val snowflakeIdGenerator = mockk<SnowflakeIdGenerator>(relaxed = true)

    private val accountProcessor = AccountPaymentProcessor(accountRepository, accountTransactionRepository)
    private val cardProcessor = CardPaymentProcessor(cardRepository)

    private val service = PaymentTransactionService(
        paymentRepository = paymentRepository,
        paymentHistoryRepository = paymentHistoryRepository,
        cardRepository = cardRepository,
        processors = listOf(accountProcessor, cardProcessor),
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
    @DisplayName("결제 완료 후 대표 계좌가 변경되어도 prepareCancel과 completeCancel은 원래 출금된 accountId 계좌로 정확히 환불한다")
    fun cancelPaymentRefundsOriginalWithdrawnAccountEvenAfterPrimaryChange() {
        val orderId = "ORD-ACC-003"
        val payment = Payment(id = 3L, orderId = orderId, buyerId = 1004L, amount = 25000L, status = PaymentStatus.SUCCESS, accountId = 10L)
        val originalAccount = Account(id = 10L, ownerId = 1004L, accountNumber = "3520000000010", balance = 75000L, status = AccountStatus.ACTIVE, isPrimary = false)

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { accountRepository.findByIdWithLock(10L) } returns originalAccount
        every { paymentRepository.save(any()) } answers { firstArg() }

        val prepared = service.prepareCancel(orderId, requesterId = 1004L, isAdmin = false)
        assertEquals(PaymentStatus.CANCELLING, prepared.status)

        val canceled = service.completeCancel(orderId)

        assertEquals(PaymentStatus.CANCELLED, canceled.status)
        assertEquals(100000L, originalAccount.balance)
        verify(exactly = 1) { accountRepository.findByIdWithLock(10L) }
        verify(exactly = 0) { accountRepository.findPrimaryByOwnerId(any()) }
    }

    @Test
    @DisplayName("취소 진행 중(CANCELLING) 실패 시 failCancel은 결제 상태를 SUCCESS로 원복하고 계좌 잔액은 변경하지 않는다")
    fun failCancelRevertsPaymentStatusToSuccess() {
        val orderId = "ORD-ACC-004"
        val payment = Payment(id = 4L, orderId = orderId, buyerId = 1004L, amount = 25000L, status = PaymentStatus.CANCELLING, accountId = 10L)

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { paymentRepository.save(any()) } answers { firstArg() }

        val reverted = service.failCancel(orderId)

        assertEquals(PaymentStatus.SUCCESS, reverted.status)
        verify(exactly = 0) { accountRepository.findByIdWithLock(any()) }
    }

    @Test
    @DisplayName("confirm 요청 금액이 주문 금액과 다르면 출금 전에 PaymentAmountMismatchException을 발생시킨다")
    fun prepareApprovalRejectsTamperedAmountBeforeWithdrawal() {
        val orderId = "ORD-TAMPER-001"
        val payment = Payment(
            id = 5L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50000L,
            paymentKey = "pay_fixed_key",
            status = PaymentStatus.PENDING
        )

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment

        assertThrows<PaymentAmountMismatchException> {
            service.prepareApproval(
                orderId = orderId,
                requesterId = 1004L,
                isAdmin = false,
                expectedPaymentKey = "pay_fixed_key",
                expectedAmount = 100L
            )
        }

        verify(exactly = 0) { accountRepository.findPrimaryByOwnerId(any()) }
        verify(exactly = 0) { accountRepository.findByIdWithLock(any()) }
        verify(exactly = 0) { paymentRepository.save(any()) }
    }

    @Test
    @DisplayName("부분 취소 시 요청한 cancelAmount만큼만 출금 계좌로 환불되고 balanceAmount가 차감된다")
    fun partialCancelRefundsExactCancelAmountAndUpdatesBalanceAmount() {
        val orderId = "ORD-PARTIAL-SVC-001"
        val payment = Payment(
            id = 6L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50000L,
            status = PaymentStatus.SUCCESS,
            accountId = 10L
        )
        val originalAccount = Account(
            id = 10L,
            ownerId = 1004L,
            accountNumber = "3520000000010",
            balance = 50000L,
            status = AccountStatus.ACTIVE,
            isPrimary = true
        )

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { accountRepository.findByIdWithLock(10L) } returns originalAccount
        every { paymentRepository.save(any()) } answers { firstArg() }

        val prepared = service.prepareCancel(
            orderId = orderId,
            requesterId = 1004L,
            isAdmin = false,
            cancelAmount = 20000L,
            cancelReason = "부분 반품"
        )
        assertEquals(PaymentStatus.CANCELLING, prepared.status)
        assertEquals(20000L, prepared.pendingCancelAmount)

        val completed = service.completeCancel(orderId)
        assertEquals(PaymentStatus.PARTIAL_CANCELLED, completed.status)
        assertEquals(30000L, completed.balanceAmount)
        assertEquals(70000L, originalAccount.balance)
    }

    @Test
    @DisplayName("카드 결제 승인 준비 시 카드 한도를 선점하고 부분 취소 시 취소 금액만큼만 카드 한도를 복원한다")
    fun cardPaymentReserveAndPartialCancelRestoreLimit() {
        val orderId = "ORD-CARD-001"
        val card = Card(
            id = 500L,
            ownerId = 1004L,
            cardCompany = "신한카드",
            maskedCardNumber = "1234-****-****-5678",
            expiryYear = 2030,
            expiryMonth = 12,
            creditLimit = 1_000_000L,
            usedAmount = 100_000L
        )
        val payment = Payment(
            id = 7L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 200_000L,
            method = PaymentMethod.CARD,
            cardId = 500L,
            installmentMonths = 3,
            status = PaymentStatus.PENDING
        )

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { cardRepository.findByIdWithLock(500L) } returns card
        every { paymentRepository.save(any()) } answers { firstArg() }

        // 1. 승인 준비 -> 카드 사용 금액 100,000 + 200,000 = 300,000
        val prepared = service.prepareApproval(orderId, requesterId = 1004L, isAdmin = false)
        assertEquals(PaymentStatus.APPROVING, prepared.status)
        assertEquals(300_000L, card.usedAmount)

        // 2. 승인 완료 (PG 승인번호 기록)
        val approved = service.completeApproval(orderId, pgApprovalNumber = "88776655")
        assertEquals(PaymentStatus.SUCCESS, approved.status)
        assertEquals("88776655", approved.pgApprovalNumber)

        // 3. 부분 취소 50,000 -> 카드 사용 금액 300,000 - 50,000 = 250,000
        service.prepareCancel(orderId, requesterId = 1004L, isAdmin = false, cancelAmount = 50_000L)
        val partialCancelled = service.completeCancel(orderId)
        assertEquals(PaymentStatus.PARTIAL_CANCELLED, partialCancelled.status)
        assertEquals(150_000L, partialCancelled.balanceAmount)
        assertEquals(250_000L, card.usedAmount)
        verify(exactly = 0) { accountRepository.findByIdWithLock(any()) }
    }

    @Test
    @DisplayName("타인의 카드로 카드 결제를 시도하면 ACCESS_DENIED 예외가 발생한다")
    fun cardPaymentWithOtherUsersCardThrowsAccessDenied() {
        val orderId = "ORD-CARD-BOLA"
        val otherCard = Card(
            id = 999L,
            ownerId = 2000L,
            cardCompany = "현대카드",
            maskedCardNumber = "5555-****-****-1111",
            expiryYear = 2030,
            expiryMonth = 12,
            creditLimit = 1_000_000L
        )
        val payment = Payment(
            id = 8L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50_000L,
            method = PaymentMethod.CARD,
            cardId = 999L,
            status = PaymentStatus.PENDING
        )

        every { paymentRepository.findByOrderIdWithLock(orderId) } returns payment
        every { cardRepository.findByIdWithLock(999L) } returns otherCard

        val ex = assertThrows<BusinessException> {
            service.prepareApproval(orderId, requesterId = 1004L, isAdmin = false)
        }
        assertEquals(ErrorCode.ACCESS_DENIED, ex.errorCode)
        assertEquals(0L, otherCard.usedAmount)
    }
}
