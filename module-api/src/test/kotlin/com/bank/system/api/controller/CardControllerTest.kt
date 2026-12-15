package com.bank.system.api.controller

import com.bank.system.api.application.CardService
import com.bank.system.api.dto.RegisterCardRequest
import com.bank.system.api.security.JwtTokenProvider
import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import com.bank.system.domain.card.Card
import com.bank.system.domain.card.CardType
import com.bank.system.domain.user.UserRole
import com.fasterxml.jackson.databind.ObjectMapper
import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.just
import io.mockk.runs
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

@WebMvcTest(CardController::class)
class CardControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper
) {

    @MockkBean
    private lateinit var cardService: CardService

    @MockkBean
    private lateinit var jwtTokenProvider: JwtTokenProvider

    private val validToken = "valid.jwt.token"

    @BeforeEach
    fun setUpAuth() {
        every { jwtTokenProvider.validateToken(validToken) } returns true
        every { jwtTokenProvider.parseClaims(validToken) } returns JwtTokenProvider.TokenClaims(
            userId = 1004L,
            email = "buyer@bank.com",
            role = UserRole.USER,
            issuedAtMs = 1000L,
            expiresAtMs = Long.MAX_VALUE
        )
    }

    @Test
    @DisplayName("인증 토큰 없이 카드 등록 요청 시 401 Unauthorized를 반환한다")
    fun registerCardWithoutTokenReturnsUnauthorized() {
        val request = RegisterCardRequest(
            cardNumber = "1234-5678-9012-3456",
            cardCompany = "신한카드",
            expiryYear = 2030,
            expiryMonth = 12
        )

        mockMvc.post("/api/v1/cards") {
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("UNAUTHORIZED") }
        }
    }

    @Test
    @DisplayName("유효한 카드 등록 요청 시 마스킹된 카드 정보와 함께 201 Created를 반환한다")
    fun registerCardSuccess() {
        val request = RegisterCardRequest(
            cardNumber = "1234-5678-9012-3456",
            cardCompany = "신한카드",
            cardType = CardType.CREDIT,
            expiryYear = 2030,
            expiryMonth = 12,
            creditLimit = 3_000_000L
        )
        val savedCard = Card(
            id = 500L,
            ownerId = 1004L,
            cardCompany = "신한카드",
            maskedCardNumber = "1234-****-****-3456",
            cardType = CardType.CREDIT,
            expiryYear = 2030,
            expiryMonth = 12,
            creditLimit = 3_000_000L,
            billingKey = "bill_test_001"
        )

        every {
            cardService.registerCard(1004L, request.cardNumber, "신한카드", CardType.CREDIT, 2030, 12, 3_000_000L)
        } returns savedCard

        mockMvc.post("/api/v1/cards") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isCreated() }
            jsonPath("$.id") { value("500") }
            jsonPath("$.maskedCardNumber") { value("1234-****-****-3456") }
            jsonPath("$.billingKey") { value("bill_test_001") }
            jsonPath("$.availableLimit") { value(3_000_000) }
        }
    }

    @Test
    @DisplayName("내 등록 카드 목록 조회 시 200 OK를 반환한다")
    fun getMyCardsSuccess() {
        val card = Card(
            id = 500L,
            ownerId = 1004L,
            cardCompany = "현대카드",
            maskedCardNumber = "5555-****-****-1111",
            expiryYear = 2030,
            expiryMonth = 6,
            creditLimit = 2_000_000L
        )
        every { cardService.getActiveCards(1004L) } returns listOf(card)

        mockMvc.get("/api/v1/cards/me") {
            header("Authorization", "Bearer $validToken")
        }.andExpect {
            status { isOk() }
            jsonPath("$[0].id") { value("500") }
            jsonPath("$[0].cardCompany") { value("현대카드") }
        }
    }

    @Test
    @DisplayName("본인 카드 삭제 시 204 No Content를 반환한다")
    fun deleteCardSuccess() {
        every { cardService.deleteCard(500L, 1004L, false) } just runs

        mockMvc.delete("/api/v1/cards/500") {
            header("Authorization", "Bearer $validToken")
        }.andExpect {
            status { isNoContent() }
        }
    }

    @Test
    @DisplayName("타인의 카드를 삭제 시도하면 403 ACCESS_DENIED를 반환한다")
    fun deleteOtherUsersCardReturnsForbidden() {
        every { cardService.deleteCard(999L, 1004L, false) } throws BusinessException(ErrorCode.ACCESS_DENIED)

        mockMvc.delete("/api/v1/cards/999") {
            header("Authorization", "Bearer $validToken")
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("ACCESS_DENIED") }
        }
    }
}
