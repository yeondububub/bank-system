package com.bank.system.api.scheduler

import com.bank.system.api.application.PaymentFacade
import com.bank.system.domain.payment.PaymentRepository
import com.bank.system.domain.payment.PaymentStatus
import com.bank.system.domain.payment.PgPort
import com.bank.system.domain.payment.PgTransactionStatus
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class ReconciliationScheduler(
    private val paymentRepository: PaymentRepository,
    private val paymentFacade: PaymentFacade,
    private val pgPort: PgPort
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 10000) // 10초마다 실행
    fun reconcilePayments() {
        // 최종 업데이트 후 10초 이상 경과하여 stuck된 건들만 DB 레벨에서 필터링 조회
        val cutoffTime = LocalDateTime.now().minusSeconds(10)
        reconcileApprovingPayments(cutoffTime)
        reconcileCancellingPayments(cutoffTime)
    }

    private fun reconcileApprovingPayments(cutoffTime: LocalDateTime) {
        val targets = paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.APPROVING, cutoffTime)
        if (targets.isEmpty()) {
            return
        }

        log.info("[Reconciliation] 승인 대기(APPROVING) 상태에서 멈춘 결제건 {}건을 발견하여 대사를 시작합니다.", targets.size)

        for (payment in targets) {
            try {
                log.info(
                    "[Reconciliation] 결제 승인 대사 진행 중 (orderId: {}, buyerId: {}, amount: {})",
                    payment.orderId, payment.buyerId, payment.amount
                )

                val pgStatus = pgPort.queryStatus(payment.orderId)
                when (pgStatus.status) {
                    PgTransactionStatus.SUCCESS -> {
                        log.info("[Reconciliation] PG사 결제 승인 확인 완료. 결제 완료 처리합니다. (orderId: {})", payment.orderId)
                        paymentFacade.completeApproval(payment.orderId)
                    }
                    PgTransactionStatus.FAILED, PgTransactionStatus.NOT_FOUND, PgTransactionStatus.CANCELLED, PgTransactionStatus.PARTIAL_CANCELLED -> {
                        log.warn("[Reconciliation] PG사 결제 실패/없음/취소 확인. 결제 실패 및 보상(환불) 처리합니다. (orderId: {})", payment.orderId)
                        paymentFacade.failApproval(payment.orderId)
                    }
                }
            } catch (e: Exception) {
                log.error("[Reconciliation] 결제 승인 대사 처리 중 오류 발생 (orderId: {})", payment.orderId, e)
            }
        }
    }

    private fun reconcileCancellingPayments(cutoffTime: LocalDateTime) {
        val targets = paymentRepository.findByStatusAndUpdatedAtBefore(PaymentStatus.CANCELLING, cutoffTime)
        if (targets.isEmpty()) {
            return
        }

        log.info("[Reconciliation] 취소 진행(CANCELLING) 상태에서 멈춘 결제건 {}건을 발견하여 대사를 시작합니다.", targets.size)

        for (payment in targets) {
            try {
                log.info(
                    "[Reconciliation] 결제 취소 대사 진행 중 (orderId: {}, buyerId: {}, amount: {})",
                    payment.orderId, payment.buyerId, payment.amount
                )

                val pgStatus = pgPort.queryStatus(payment.orderId)
                when (pgStatus.status) {
                    PgTransactionStatus.CANCELLED, PgTransactionStatus.PARTIAL_CANCELLED, PgTransactionStatus.NOT_FOUND -> {
                        log.info("[Reconciliation] PG사 결제 취소(전체/부분) 확인 완료. 환불 및 취소 완료 처리합니다. (orderId: {})", payment.orderId)
                        paymentFacade.completeCancel(payment.orderId)
                    }
                    PgTransactionStatus.SUCCESS -> {
                        log.warn("[Reconciliation] PG사 결제 승인 유지 확인. 취소 실패(SUCCESS 원복) 처리합니다. (orderId: {})", payment.orderId)
                        paymentFacade.failCancel(payment.orderId)
                    }
                    PgTransactionStatus.FAILED -> {
                        log.error("[Reconciliation] 취소 대사 중 예상치 못한 PG 상태(FAILED) 감지. 수동 확인이 필요합니다. (orderId: {})", payment.orderId)
                    }
                }
            } catch (e: Exception) {
                log.error("[Reconciliation] 결제 취소 대사 처리 중 오류 발생 (orderId: {})", payment.orderId, e)
            }
        }
    }
}
