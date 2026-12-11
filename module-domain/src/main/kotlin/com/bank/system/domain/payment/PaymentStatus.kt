package com.bank.system.domain.payment

enum class PaymentStatus {
    PENDING,
    APPROVING,
    SUCCESS,
    FAILED,
    CANCELLING,
    CANCELLED
}