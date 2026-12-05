package com.bank.system.domain.payment

interface PgPort {
    fun pay(orderId: String, amount: Long): Boolean
    fun cancel(orderId: String, amount: Long): Boolean
    fun queryStatus(orderId: String): PgStatusResponse
}
