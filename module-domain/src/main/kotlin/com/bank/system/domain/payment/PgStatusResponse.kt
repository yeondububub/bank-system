package com.bank.system.domain.payment

enum class PgTransactionStatus {
    SUCCESS,
    FAILED,
    PARTIAL_CANCELLED,
    CANCELLED,
    NOT_FOUND
}

data class PgStatusResponse(
    val status: PgTransactionStatus,
    val transactionId: String?
)
