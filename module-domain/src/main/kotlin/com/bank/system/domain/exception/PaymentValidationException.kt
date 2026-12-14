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
