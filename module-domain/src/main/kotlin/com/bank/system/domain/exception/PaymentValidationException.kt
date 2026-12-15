package com.bank.system.domain.exception

import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode

class PaymentAmountMismatchException(
    expected: Long,
    actual: Long
) : BusinessException(
    ErrorCode.PAYMENT_AMOUNT_MISMATCH,
    "결제 요청 금액이 주문 금액과 일치하지 않습니다. (주문 금액: $expected, 요청 금액: $actual)"
)

class PaymentKeyMismatchException(
    message: String = ErrorCode.PAYMENT_KEY_MISMATCH.message
) : BusinessException(ErrorCode.PAYMENT_KEY_MISMATCH, message)

class InvalidCancelAmountException(
    requestedAmount: Long,
    balanceAmount: Long
) : BusinessException(
    ErrorCode.INVALID_CANCEL_AMOUNT,
    "취소 요청 금액이 유효하지 않습니다. (요청 금액: $requestedAmount, 잔여 취소 가능 금액: $balanceAmount)"
)
