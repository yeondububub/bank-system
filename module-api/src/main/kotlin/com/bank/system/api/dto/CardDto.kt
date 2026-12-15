package com.bank.system.api.dto

import com.bank.system.domain.card.Card
import com.bank.system.domain.card.CardStatus
import com.bank.system.domain.card.CardType
import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import java.time.LocalDateTime

data class RegisterCardRequest(
    @field:NotBlank(message = "카드 번호는 필수입니다.")
    val cardNumber: String,

    @field:NotBlank(message = "카드사 이름은 필수입니다.")
    val cardCompany: String,

    val cardType: CardType = CardType.CREDIT,

    @field:Min(value = 2024, message = "유효기간 연도가 올바르지 않습니다.")
    @field:Max(value = 2099, message = "유효기간 연도가 올바르지 않습니다.")
    val expiryYear: Int,

    @field:Min(value = 1, message = "유효기간 월은 1~12 사이여야 합니다.")
    @field:Max(value = 12, message = "유효기간 월은 1~12 사이여야 합니다.")
    val expiryMonth: Int,

    @field:Min(value = 10000, message = "카드 한도는 최소 10,000원 이상이어야 합니다.")
    val creditLimit: Long = 3_000_000L
)

data class CardResponse(
    @JsonSerialize(using = ToStringSerializer::class)
    val id: Long,
    @JsonSerialize(using = ToStringSerializer::class)
    val ownerId: Long,
    val cardCompany: String,
    val maskedCardNumber: String,
    val cardType: CardType,
    val expiryYear: Int,
    val expiryMonth: Int,
    val creditLimit: Long,
    val usedAmount: Long,
    val availableLimit: Long,
    val status: CardStatus,
    val billingKey: String,
    val createdAt: LocalDateTime
) {
    companion object {
        fun from(card: Card): CardResponse {
            return CardResponse(
                id = card.id!!,
                ownerId = card.ownerId,
                cardCompany = card.cardCompany,
                maskedCardNumber = card.maskedCardNumber,
                cardType = card.cardType,
                expiryYear = card.expiryYear,
                expiryMonth = card.expiryMonth,
                creditLimit = card.creditLimit,
                usedAmount = card.usedAmount,
                availableLimit = card.availableLimit(),
                status = card.status,
                billingKey = card.billingKey,
                createdAt = card.createdAt
            )
        }
    }
}
