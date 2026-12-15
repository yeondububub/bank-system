package com.bank.system.domain.exception

import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode

class CardNotFoundException(
    cardId: Any
) : BusinessException(ErrorCode.CARD_NOT_FOUND, "카드 정보를 찾을 수 없습니다. (id: $cardId)")

class CardLimitExceededException(
    requestedAmount: Long,
    availableLimit: Long
) : BusinessException(
    ErrorCode.CARD_LIMIT_EXCEEDED,
    "카드 결제 한도를 초과했습니다. (요청 금액: $requestedAmount, 잔여 한도: $availableLimit)"
)

class CardExpiredException(
    message: String = ErrorCode.CARD_EXPIRED.message
) : BusinessException(ErrorCode.CARD_EXPIRED, message)

class InvalidCardStateException(
    status: Any
) : BusinessException(ErrorCode.INVALID_CARD_STATE, "사용할 수 없는 카드 상태입니다. (현재 상태: $status)")
