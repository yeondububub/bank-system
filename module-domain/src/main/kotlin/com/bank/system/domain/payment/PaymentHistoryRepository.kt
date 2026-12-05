package com.bank.system.domain.payment

interface PaymentHistoryRepository {
    fun save(history: PaymentHistory): PaymentHistory
}