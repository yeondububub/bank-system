package com.bank.system.api.controller

import com.bank.system.api.application.PaymentFacade
import com.bank.system.api.security.JwtTokenProvider
import com.bank.system.api.dto.PaymentCancelRequest
import com.bank.system.api.dto.PaymentConfirmRequest
import com.bank.system.api.dto.PaymentRequest
import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import com.bank.system.domain.exception.PaymentAmountMismatchException
import com.bank.system.domain.payment.Payment
import com.bank.system.domain.payment.PaymentMethod
import com.bank.system.domain.payment.PaymentStatus
import com.bank.system.domain.user.UserRole
import com.bank.system.domain.exception.PaymentNotFoundException
import com.fasterxml.jackson.databind.ObjectMapper
import com.ninjasquad.springmockk.MockkBean
import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

@WebMvcTest(PaymentController::class)
class PaymentControllerTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper
) {

    @MockkBean
    private lateinit var paymentFacade: PaymentFacade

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
    @DisplayName("인증 토큰 없이 결제 API 요청 시 401 Unauthorized를 반환한다")
    fun requestWithoutTokenReturnsUnauthorized() {
        val request = PaymentRequest(
            orderId = "ORD-12345",
            buyerId = 1004L,
            amount = 50000L
        )

        mockMvc.post("/api/v1/payments") {
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("UNAUTHORIZED") }
        }
    }

    @Test
    @DisplayName("결제 생성 요청이 유효하면 201 Created를 반환한다")
    fun createPaymentSuccess() {
        val request = PaymentRequest(
            orderId = "ORD-12345",
            buyerId = 1004L,
            amount = 50000L
        )
        val expectedPayment = Payment(
            id = 1L,
            orderId = request.orderId,
            buyerId = request.buyerId,
            amount = request.amount,
            paymentKey = "pay_test_key_001",
            orderName = request.orderName,
            method = request.method,
            status = PaymentStatus.PENDING
        )

        every {
            paymentFacade.createPayment(
                request.orderId,
                request.buyerId,
                request.amount,
                request.orderName,
                request.method,
                request.cardId,
                request.installmentMonths
            )
        } returns expectedPayment

        mockMvc.post("/api/v1/payments") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isCreated() }
            jsonPath("$.paymentId") { value("1") }
            jsonPath("$.paymentKey") { value("pay_test_key_001") }
            jsonPath("$.orderId") { value(request.orderId) }
            jsonPath("$.orderName") { value("일반 결제") }
            jsonPath("$.method") { value("ACCOUNT") }
            jsonPath("$.amount") { value(request.amount) }
            jsonPath("$.status") { value("PENDING") }
        }
    }

    @Test
    @DisplayName("타인의 buyerId로 결제 생성 요청 시 403 ACCESS_DENIED를 반환한다 (BOLA 방어)")
    fun createPaymentOtherBuyerReturnsForbidden() {
        val request = PaymentRequest(
            orderId = "ORD-12345",
            buyerId = 9999L, // 로그인 유저(1004L)와 불일치
            amount = 50000L
        )

        mockMvc.post("/api/v1/payments") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("ACCESS_DENIED") }
        }

        verify(exactly = 0) { paymentFacade.createPayment(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    @DisplayName("결제 금액이 100원 미만이면 400 Bad Request를 반환한다")
    fun createPaymentValidationFailure() {
        val request = PaymentRequest(
            orderId = "ORD-12345",
            buyerId = 1004L,
            amount = 50L // Min value is 100
        )

        mockMvc.post("/api/v1/payments") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
            jsonPath("$.message") { value("최소 결제 금액은 100원 입니다.") }
        }
    }

    @Test
    @DisplayName("결제 승인이 성공하면 200 OK를 반환한다")
    fun approvePaymentSuccess() {
        val orderId = "ORD-12345"
        val expectedPayment = Payment(
            id = 1L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50000L,
            status = PaymentStatus.SUCCESS
        )

        every { paymentFacade.approvePayment(orderId, 1004L, false) } returns expectedPayment

        mockMvc.post("/api/v1/payments/$orderId/approve") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
        }.andExpect {
            status { isOk() }
            jsonPath("$.status") { value("SUCCESS") }
        }
    }

    @Test
    @DisplayName("타인의 결제를 승인 시도하면 403 ACCESS_DENIED를 반환한다 (BOLA 방어)")
    fun approvePaymentOtherBuyerReturnsForbidden() {
        val orderId = "ORD-OTHER"

        every { paymentFacade.approvePayment(orderId, 1004L, false) } throws BusinessException(ErrorCode.ACCESS_DENIED)

        mockMvc.post("/api/v1/payments/$orderId/approve") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("ACCESS_DENIED") }
        }
    }

    @Test
    @DisplayName("결제 승인 대상 주문을 찾을 수 없으면 404 Not Found를 반환한다")
    fun approvePaymentNotFound() {
        val orderId = "ORD-NOT-FOUND"

        every { paymentFacade.approvePayment(orderId, 1004L, false) } throws PaymentNotFoundException(orderId)

        mockMvc.post("/api/v1/payments/$orderId/approve") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
        }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("PAYMENT_NOT_FOUND") }
        }
    }

    @Test
    @DisplayName("결제 취소가 성공하면 200 OK를 반환한다")
    fun cancelPaymentSuccess() {
        val orderId = "ORD-12345"
        val expectedPayment = Payment(
            id = 1L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50000L,
            status = PaymentStatus.CANCELLED
        )

        every { paymentFacade.cancelPayment(orderId, 1004L, false, null, null) } returns expectedPayment

        mockMvc.post("/api/v1/payments/$orderId/cancel") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
        }.andExpect {
            status { isOk() }
            jsonPath("$.status") { value("CANCELLED") }
        }
    }

    @Test
    @DisplayName("부분 취소 금액과 사유를 전달하면 200 OK와 잔여 balanceAmount를 반환한다")
    fun partialCancelPaymentSuccess() {
        val orderId = "ORD-PARTIAL-CTRL"
        val request = PaymentCancelRequest(cancelAmount = 20000L, cancelReason = "부분 반품")
        val expectedPayment = Payment(
            id = 2L,
            orderId = orderId,
            buyerId = 1004L,
            amount = 50000L,
            balanceAmount = 30000L,
            status = PaymentStatus.PARTIAL_CANCELLED
        )

        every { paymentFacade.cancelPayment(orderId, 1004L, false, 20000L, "부분 반품") } returns expectedPayment

        mockMvc.post("/api/v1/payments/$orderId/cancel") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isOk() }
            jsonPath("$.status") { value("PARTIAL_CANCELLED") }
            jsonPath("$.balanceAmount") { value(30000) }
        }
    }

    @Test
    @DisplayName("타인의 결제를 취소 시도하면 403 ACCESS_DENIED를 반환한다 (BOLA 방어)")
    fun cancelPaymentOtherBuyerReturnsForbidden() {
        val orderId = "ORD-OTHER"

        every { paymentFacade.cancelPayment(orderId, 1004L, false, null, null) } throws BusinessException(ErrorCode.ACCESS_DENIED)

        mockMvc.post("/api/v1/payments/$orderId/cancel") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("ACCESS_DENIED") }
        }
    }

    @Test
    @DisplayName("토스 스타일 결제 승인(confirm) 요청이 성공하면 200 OK와 approvedAt을 반환한다")
    fun confirmPaymentSuccess() {
        val request = PaymentConfirmRequest(
            paymentKey = "pay_confirm_001",
            orderId = "ORD-CONFIRM-001",
            amount = 50000L
        )
        val approved = Payment(
            id = 10L,
            orderId = request.orderId,
            buyerId = 1004L,
            amount = request.amount,
            paymentKey = request.paymentKey,
            orderName = "맥북 파우치",
            method = PaymentMethod.ACCOUNT,
            status = PaymentStatus.APPROVING
        ).apply { approve() }

        every {
            paymentFacade.confirmPayment(request.paymentKey, request.orderId, request.amount, 1004L, false)
        } returns approved

        mockMvc.post("/api/v1/payments/confirm") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isOk() }
            jsonPath("$.paymentKey") { value("pay_confirm_001") }
            jsonPath("$.orderName") { value("맥북 파우치") }
            jsonPath("$.status") { value("SUCCESS") }
            jsonPath("$.approvedAt") { isNotEmpty() }
        }
    }

    @Test
    @DisplayName("결제 승인(confirm) 시 금액이 위변조되면 400 PAYMENT_AMOUNT_MISMATCH를 반환한다")
    fun confirmPaymentAmountMismatchReturnsBadRequest() {
        val request = PaymentConfirmRequest(
            paymentKey = "pay_confirm_002",
            orderId = "ORD-CONFIRM-002",
            amount = 100L
        )

        every {
            paymentFacade.confirmPayment(request.paymentKey, request.orderId, request.amount, 1004L, false)
        } throws PaymentAmountMismatchException(expected = 50000L, actual = 100L)

        mockMvc.post("/api/v1/payments/confirm") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("PAYMENT_AMOUNT_MISMATCH") }
        }
    }

    @Test
    @DisplayName("paymentKey로 본인 결제 내역을 단건 조회할 수 있다")
    fun getPaymentByKeySuccess() {
        val paymentKey = "pay_lookup_001"
        val payment = Payment(
            id = 11L,
            orderId = "ORD-LOOKUP-001",
            buyerId = 1004L,
            amount = 25000L,
            paymentKey = paymentKey,
            orderName = "커피 원두 1kg",
            method = PaymentMethod.ACCOUNT,
            status = PaymentStatus.SUCCESS
        )

        every { paymentFacade.getPaymentByKey(paymentKey, 1004L, false) } returns payment

        mockMvc.get("/api/v1/payments/$paymentKey") {
            header("Authorization", "Bearer $validToken")
        }.andExpect {
            status { isOk() }
            jsonPath("$.paymentKey") { value(paymentKey) }
            jsonPath("$.orderId") { value("ORD-LOOKUP-001") }
            jsonPath("$.orderName") { value("커피 원두 1kg") }
        }
    }

    @Test
    @DisplayName("카드 결제 생성 요청 시 cardId와 installmentMonths가 반영되어 201 Created를 반환한다")
    fun createCardPaymentSuccess() {
        val request = PaymentRequest(
            orderId = "ORD-CARD-CTRL-001",
            buyerId = 1004L,
            amount = 120000L,
            orderName = "무선 이어폰",
            method = PaymentMethod.CARD,
            cardId = 500L,
            installmentMonths = 3
        )
        val expectedPayment = Payment(
            id = 20L,
            orderId = request.orderId,
            buyerId = request.buyerId,
            amount = request.amount,
            paymentKey = "pay_card_ctrl_001",
            orderName = request.orderName,
            method = PaymentMethod.CARD,
            cardId = 500L,
            installmentMonths = 3,
            status = PaymentStatus.PENDING
        )

        every {
            paymentFacade.createPayment(
                request.orderId,
                request.buyerId,
                request.amount,
                request.orderName,
                PaymentMethod.CARD,
                500L,
                3
            )
        } returns expectedPayment

        mockMvc.post("/api/v1/payments") {
            header("Authorization", "Bearer $validToken")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(request)
        }.andExpect {
            status { isCreated() }
            jsonPath("$.method") { value("CARD") }
            jsonPath("$.cardId") { value("500") }
            jsonPath("$.installmentMonths") { value(3) }
        }
    }
}
