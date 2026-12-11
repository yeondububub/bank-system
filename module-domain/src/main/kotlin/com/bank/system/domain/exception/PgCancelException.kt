package com.bank.system.domain.exception

import com.bank.system.common.exception.BusinessException
import com.bank.system.common.exception.ErrorCode

class PgCancelException(
    message: String = ErrorCode.PG_CANCEL_FAILED.message
) : BusinessException(ErrorCode.PG_CANCEL_FAILED, message)
