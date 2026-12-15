package com.bank.system.domain.card

import com.bank.system.domain.exception.CardExpiredException
import com.bank.system.domain.exception.CardLimitExceededException
import com.bank.system.domain.exception.InvalidCardStateException
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

class Card(
    val id: Long? = null,
    val ownerId: Long,
    val cardCompany: String,
    val maskedCardNumber: String,
    val cardType: CardType = CardType.CREDIT,
    val expiryYear: Int,
    val expiryMonth: Int,
    val creditLimit: Long,
    var usedAmount: Long = 0L,
    var status: CardStatus = CardStatus.ACTIVE,
    val billingKey: String = generateBillingKey(),
    val createdAt: LocalDateTime = LocalDateTime.now(),
    var updatedAt: LocalDateTime = LocalDateTime.now()
) {
    companion object {
        fun generateBillingKey(): String {
            return "bill_" + UUID.randomUUID().toString().replace("-", "")
        }

        /**
         * 카드 번호 원문(PAN)을 저장하지 않기 위해 앞 4자리와 뒤 4자리만 남기고 마스킹합니다.
         */
        fun maskCardNumber(rawNumber: String): String {
            val digits = rawNumber.replace("-", "").replace(" ", "")
            require(digits.length in 15..16 && digits.all { it.isDigit() }) {
                "카드 번호는 15~16자리 숫자여야 합니다."
            }
            val first4 = digits.substring(0, 4)
            val last4 = digits.substring(digits.length - 4)
            return "$first4-****-****-$last4"
        }
    }

    init {
        require(cardCompany.isNotBlank()) { "카드사 이름은 필수입니다." }
        require(expiryMonth in 1..12) { "유효기간 월은 1~12 사이여야 합니다." }
        require(expiryYear >= 2000) { "유효기간 연도가 올바르지 않습니다." }
        require(creditLimit > 0L) { "카드 한도는 0보다 커야 합니다." }
        require(usedAmount >= 0L) { "사용 금액은 0 이상이어야 합니다." }
    }

    fun isExpired(now: YearMonth = YearMonth.now()): Boolean {
        return YearMonth.of(expiryYear, expiryMonth).isBefore(now)
    }

    fun availableLimit(): Long = (creditLimit - usedAmount).coerceAtLeast(0L)

    fun useLimit(amount: Long, now: YearMonth = YearMonth.now()) {
        if (status != CardStatus.ACTIVE) {
            throw InvalidCardStateException(status)
        }
        if (isExpired(now)) {
            throw CardExpiredException()
        }
        require(amount > 0L) { "결제 금액은 0보다 커야 합니다." }
        if (usedAmount + amount > creditLimit) {
            throw CardLimitExceededException(requestedAmount = amount, availableLimit = availableLimit())
        }
        usedAmount += amount
        updatedAt = LocalDateTime.now()
    }

    fun restoreLimit(amount: Long) {
        require(amount > 0L) { "복원 금액은 0보다 커야 합니다." }
        usedAmount = (usedAmount - amount).coerceAtLeast(0L)
        updatedAt = LocalDateTime.now()
    }

    fun delete() {
        if (status == CardStatus.DELETED) {
            throw InvalidCardStateException(status)
        }
        status = CardStatus.DELETED
        updatedAt = LocalDateTime.now()
    }
}
