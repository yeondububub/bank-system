package com.bank.system.api.application.strategy

import com.bank.system.domain.account.Account
import com.bank.system.domain.account.AccountRepository
import com.bank.system.domain.account.AccountTransaction
import com.bank.system.domain.account.AccountTransactionRepository
import com.bank.system.domain.account.TransactionType
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentMethod
import org.springframework.stereotype.Component

@Component
class AccountPaymentProcessor(
    private val accountRepository: AccountRepository,
    private val accountTransactionRepository: AccountTransactionRepository
) : PaymentMethodProcessor {

    override val supportedMethod: PaymentMethod = PaymentMethod.ACCOUNT

    override fun reserve(payment: Payment) {
        val candidateAccount = accountRepository.findPrimaryByOwnerId(payment.buyerId)
            ?: accountRepository.findAllByOwnerId(payment.buyerId).firstOrNull()
            ?: throw IllegalArgumentException("계좌 정보를 찾을 수 없습니다. (buyerId: ${payment.buyerId})")

        val accountId = requireNotNull(candidateAccount.id) { "계좌 ID가 존재하지 않습니다." }
        // 동일 사용자의 서로 다른 주문이 동시에 출금할 때 잔액 갱신 유실 방지를 위해 계좌 행 비관적 락 획득
        val account = accountRepository.findByIdWithLock(accountId) ?: candidateAccount

        account.withdraw(payment.amount)
        payment.prepareApproval(accountId = accountId)

        accountRepository.save(account)
        accountTransactionRepository.save(
            AccountTransaction(
                accountNumber = account.accountNumber,
                type = TransactionType.PAYMENT,
                amount = payment.amount,
                balanceAfter = account.balance,
                memo = "결제 승인 요청 (${payment.orderId})"
            )
        )
    }

    override fun releaseOnApprovalFail(payment: Payment) {
        val account = resolveAccountForRefundWithLock(payment)
        account.deposit(payment.amount)
        payment.fail()

        accountRepository.save(account)
        accountTransactionRepository.save(
            AccountTransaction(
                accountNumber = account.accountNumber,
                type = TransactionType.REFUND,
                amount = payment.amount,
                balanceAfter = account.balance,
                memo = "결제 승인 실패 환불 (${payment.orderId})"
            )
        )
    }

    override fun refundOnCancel(payment: Payment, refundedAmount: Long) {
        val account = resolveAccountForRefundWithLock(payment)
        account.deposit(refundedAmount)
        accountRepository.save(account)

        val reasonSuffix = payment.lastCancelReason?.takeIf { it.isNotBlank() }?.let { " - $it" } ?: ""
        accountTransactionRepository.save(
            AccountTransaction(
                accountNumber = account.accountNumber,
                type = TransactionType.REFUND,
                amount = refundedAmount,
                balanceAfter = account.balance,
                memo = "결제 취소 환불 (${payment.orderId})$reasonSuffix"
            )
        )
    }

    private fun resolveAccountForRefundWithLock(payment: Payment): Account {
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
}
