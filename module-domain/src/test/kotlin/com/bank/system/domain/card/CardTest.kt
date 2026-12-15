package com.bank.system.domain.card

import com.bank.system.domain.exception.CardExpiredException
import com.bank.system.domain.exception.CardLimitExceededException
import com.bank.system.domain.exception.InvalidCardStateException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.YearMonth

class CardTest {

    @Test
    fun `카드 번호 마스킹 시 앞 4자리와 뒤 4자리만 노출된다`() {
        val masked = Card.maskCardNumber("1234-5678-9012-3456")
        assertThat(masked).isEqualTo("1234-****-****-3456")
    }

    @Test
    fun `카드 번호가 15~16자리 숫자가 아니면 예외가 발생한다`() {
        assertThrows<IllegalArgumentException> {
            Card.maskCardNumber("1234-5678")
        }
    }

    @Test
    fun `카드 한도 차감 및 복원이 정확히 동작한다`() {
        val card = Card(
            id = 1L,
            ownerId = 1004L,
            cardCompany = "신한카드",
            maskedCardNumber = "1234-****-****-5678",
            expiryYear = 2030,
            expiryMonth = 12,
            creditLimit = 1_000_000L
        )

        card.useLimit(300_000L, now = YearMonth.of(2026, 12))
        assertThat(card.usedAmount).isEqualTo(300_000L)
        assertThat(card.availableLimit()).isEqualTo(700_000L)

        card.restoreLimit(100_000L)
        assertThat(card.usedAmount).isEqualTo(200_000L)
        assertThat(card.availableLimit()).isEqualTo(800_000L)
    }

    @Test
    fun `잔여 한도를 초과하여 결제하면 CardLimitExceededException이 발생한다`() {
        val card = Card(
            id = 2L,
            ownerId = 1004L,
            cardCompany = "현대카드",
            maskedCardNumber = "5555-****-****-1111",
            expiryYear = 2030,
            expiryMonth = 12,
            creditLimit = 100_000L,
            usedAmount = 80_000L
        )

        assertThrows<CardLimitExceededException> {
            card.useLimit(30_000L, now = YearMonth.of(2026, 12))
        }
    }

    @Test
    fun `유효기간이 만료된 카드는 한도 사용 시 CardExpiredException이 발생한다`() {
        val card = Card(
            id = 3L,
            ownerId = 1004L,
            cardCompany = "국민카드",
            maskedCardNumber = "4444-****-****-2222",
            expiryYear = 2025,
            expiryMonth = 5,
            creditLimit = 500_000L
        )

        assertThrows<CardExpiredException> {
            card.useLimit(10_000L, now = YearMonth.of(2026, 12))
        }
    }

    @Test
    fun `삭제된 카드는 다시 삭제하거나 결제에 사용할 수 없다`() {
        val card = Card(
            id = 4L,
            ownerId = 1004L,
            cardCompany = "삼성카드",
            maskedCardNumber = "9999-****-****-8888",
            expiryYear = 2030,
            expiryMonth = 12,
            creditLimit = 500_000L
        )

        card.delete()
        assertThat(card.status).isEqualTo(CardStatus.DELETED)

        assertThrows<InvalidCardStateException> {
            card.useLimit(10_000L, now = YearMonth.of(2026, 12))
        }
        assertThrows<InvalidCardStateException> {
            card.delete()
        }
    }
}
