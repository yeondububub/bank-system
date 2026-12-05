package com.bank.system.domain.outbox

enum class OutboxMessageStatus {
    PENDING,
    PROCESSED,
    FAILED
}
