package com.bank.system.domain.payment

interface PgPort {
    fun pay(orderId: String, amount: Long): Boolean
    fun payCard(orderId: String, amount: Long, billingKey: String, installmentMonths: Int): PgCardPayResult
    fun cancel(orderId: String, amount: Long): Boolean
    fun queryStatus(orderId: String): PgStatusResponse
}

data class PgCardPayResult(
    val success: Boolean,
    val transactionId: String? = null,
    val approvalNumber: String? = null,
    val message: String? = null
)
