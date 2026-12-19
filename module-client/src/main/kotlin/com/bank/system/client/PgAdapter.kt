package com.bank.system.client

import com.bank.system.domain.payment.PgCardPayResult
import com.bank.system.domain.payment.PgPort
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker
import org.springframework.stereotype.Component

@Component
class PgAdapter(
    private val pgFeignClient: PgFeignClient
) : PgPort {

    @CircuitBreaker(name = "pgCircuitBreaker", fallbackMethod = "payFallback")
    override fun pay(orderId: String, amount: Long): Boolean {
        return try {
            val response = pgFeignClient.requestPayment(PgPaymentRequest(orderId, amount))
            response.success
        } catch (e: Exception) {
            throw e
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun payFallback(orderId: String, amount: Long, t: Throwable): Boolean {
        // PG사 호출 실패 또는 서킷 오픈 시 처리 로직
        // 결제를 승인할 수 없으므로 false 반환
        return false
    }

    @CircuitBreaker(name = "pgCircuitBreaker", fallbackMethod = "payCardFallback")
    override fun payCard(
        orderId: String,
        amount: Long,
        billingKey: String,
        installmentMonths: Int
    ): PgCardPayResult {
        val response = pgFeignClient.requestCardPayment(
            PgCardPaymentRequest(
                orderId = orderId,
                amount = amount,
                billingKey = billingKey,
                installmentMonths = installmentMonths
            )
        )
        return PgCardPayResult(
            success = response.success,
            transactionId = response.transactionId,
            approvalNumber = response.approvalNumber,
            message = response.message
        )
    }

    @Suppress("UNUSED_PARAMETER")
    fun payCardFallback(
        orderId: String,
        amount: Long,
        billingKey: String,
        installmentMonths: Int,
        t: Throwable
    ): PgCardPayResult {
        return PgCardPayResult(success = false, message = "PG_CARD_CIRCUIT_OPEN")
    }

    @CircuitBreaker(name = "pgCircuitBreaker", fallbackMethod = "cancelFallback")
    override fun cancel(orderId: String, amount: Long): Boolean {
        return try {
            val response = pgFeignClient.cancelPayment(PgCancelRequest(orderId, amount))
            response.success
        } catch (e: Exception) {
            throw e
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun cancelFallback(orderId: String, amount: Long, t: Throwable): Boolean {
        // 취소 실패 또는 서킷 오픈 시 환불을 완료할 수 없으므로 false 반환
        return false
    }

    override fun queryStatus(orderId: String): com.bank.system.domain.payment.PgStatusResponse {
        return try {
            val response = pgFeignClient.queryPayment(orderId)
            val status = when {
                !response.exists -> com.bank.system.domain.payment.PgTransactionStatus.NOT_FOUND
                response.status == "SUCCESS" -> com.bank.system.domain.payment.PgTransactionStatus.SUCCESS
                response.status == "PARTIAL_CANCELLED" -> com.bank.system.domain.payment.PgTransactionStatus.PARTIAL_CANCELLED
                response.status == "CANCELLED" -> com.bank.system.domain.payment.PgTransactionStatus.CANCELLED
                else -> com.bank.system.domain.payment.PgTransactionStatus.FAILED
            }
            com.bank.system.domain.payment.PgStatusResponse(
                status = status,
                transactionId = if (response.exists) response.transactionId else null
            )
        } catch (e: Exception) {
            throw e
        }
    }
}
