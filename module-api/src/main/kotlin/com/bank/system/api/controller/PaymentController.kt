package com.bank.system.api.controller

import com.bank.system.api.application.PaymentFacade
import com.bank.system.api.security.AuthenticatedUser
import com.bank.system.api.security.LoginUser
import com.bank.system.api.dto.PaymentCancelRequest
import com.bank.system.api.dto.PaymentConfirmRequest
import com.bank.system.api.dto.PaymentRequest
import com.bank.system.api.dto.PaymentResponse
import com.bank.system.common.Idempotent
import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/payments")
class PaymentController(
    private val paymentFacade: PaymentFacade
) {
    @Idempotent
    @PostMapping
    fun createPayment(
        @Valid @RequestBody request: PaymentRequest,
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<PaymentResponse> {
        if (!loginUser.isAdmin() && request.buyerId != loginUser.userId) {
            throw BusinessException(ErrorCode.ACCESS_DENIED)
        }

        val payment = paymentFacade.createPayment(
            orderId = request.orderId,
            buyerId = request.buyerId,
            amount = request.amount,
            orderName = request.orderName,
            method = request.method,
            cardId = request.cardId,
            installmentMonths = request.installmentMonths
        )
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(PaymentResponse.from(payment))
    }

    @Idempotent
    @PostMapping("/confirm")
    fun confirmPayment(
        @Valid @RequestBody request: PaymentConfirmRequest,
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<PaymentResponse> {
        val approvedPayment = paymentFacade.confirmPayment(
            paymentKey = request.paymentKey,
            orderId = request.orderId,
            amount = request.amount,
            requesterId = loginUser.userId,
            isAdmin = loginUser.isAdmin()
        )

        return ResponseEntity.ok(PaymentResponse.from(approvedPayment))
    }

    @GetMapping("/{paymentKey}")
    fun getPaymentByKey(
        @PathVariable paymentKey: String,
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<PaymentResponse> {
        val payment = paymentFacade.getPaymentByKey(
            paymentKey = paymentKey,
            requesterId = loginUser.userId,
            isAdmin = loginUser.isAdmin()
        )

        return ResponseEntity.ok(PaymentResponse.from(payment))
    }

    @Idempotent
    @PostMapping("/{orderId}/approve")
    fun approvePayment(
        @PathVariable orderId: String,
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<PaymentResponse> {
        val approvedPayment = paymentFacade.approvePayment(
            orderId = orderId,
            requesterId = loginUser.userId,
            isAdmin = loginUser.isAdmin()
        )

        return ResponseEntity.ok(PaymentResponse.from(approvedPayment))
    }

    @Idempotent
    @PostMapping("/{orderId}/cancel")
    fun cancelPayment(
        @PathVariable orderId: String,
        @RequestBody(required = false) request: PaymentCancelRequest? = null,
        @LoginUser loginUser: AuthenticatedUser
    ): ResponseEntity<PaymentResponse> {
        val canceledPayment = paymentFacade.cancelPayment(
            orderId = orderId,
            requesterId = loginUser.userId,
            isAdmin = loginUser.isAdmin(),
            cancelAmount = request?.cancelAmount,
            cancelReason = request?.cancelReason
        )

        return ResponseEntity.ok(PaymentResponse.from(canceledPayment))
    }
}