# ADR-0010: 결제 취소 및 계좌 환불(Cancel & Refund) 아키텍처 설계

- **상태(Status)**: Accepted
- **영향 범위**: `module-domain`, `module-client`, `module-pg`, `module-api`

---

## 1. 배경 (Context)
결제 생성(`PENDING`)과 승인(`SUCCESS`)만으로는 완전한 상거래 라이프사이클을 지원할 수 없습니다.
이미 승인이 완료된 결제 건에 대해 사용자가 취소를 요청할 경우, 외부 PG사 결제 취소와 내부 계좌 잔액 환불(원복), 그리고 취소 이력 및 아웃박스 이벤트 발행까지 일관되게 처리하는 취소 아키텍처가 필요했습니다.

---

## 2. 결정 사항 (Decision)
기존 결제 승인 파이프라인과 동일한 동시성·멱등성·장애 격리 원칙을 적용하여 `PaymentFacade.cancelPayment` 및 `POST /api/v1/payments/{orderId}/cancel` API를 구축합니다.

1. **2단계 취소 상태 머신 및 부분 취소/환불 규칙 캡슐화 (`module-domain`)**:
   - `PaymentStatus.CANCELLING`, `PaymentStatus.PARTIAL_CANCELLED` 상태를 도입하고 `balanceAmount`(잔여 취소 가능 금액) 및 `pendingCancelAmount`(진행 중 취소 금액)를 영속화합니다.
   - `Payment.prepareCancel(cancelAmount, cancelReason)` (`SUCCESS`/`PARTIAL_CANCELLED → CANCELLING`), `Payment.completeCancel()` (`CANCELLING → PARTIAL_CANCELLED` 또는 `CANCELLED`), `Payment.failCancel()` (`CANCELLING →` 이전 상태 원복) 메서드로 다중 부분 취소 불변식을 강제합니다.
   - 환불은 결제 승인 시 영속화된 `payment.accountId` 계좌를 비관적 락으로 조회한 뒤 `Account.deposit(refundedAmount)`로 정확한 취소 금액만 원복하고, `PaymentCanceledEvent` 도메인 이벤트를 발행합니다.
2. **외부 PG 취소 연동 및 트랜잭션 분리 (`module-client`, `module-pg`, `module-api`)**:
   - `PaymentTransactionService`에서 `PgPort` 의존성을 제거하여 `@Transactional` 내부에서 외부 네트워크 I/O가 발생하지 않도록 구조적으로 차단합니다.
   - `PaymentFacade.cancelPayment`는 `@DistributedLock(prefix = "ORDER", key = "#orderId")` 보호 하에 **1단계(`prepareCancel` 짧은 TX) → 2단계(`pgPort.cancel` 트랜잭션 외부 호출) → 3단계(`completeCancel` 또는 `failCancel` 짧은 TX)** 순으로 실행합니다.
   - `module-pg`는 취소 시 레코드를 삭제하는 대신 `CANCELLED` 상태로 보관하고, `PgAdapter.queryStatus`는 이를 `PgTransactionStatus.CANCELLED`로 매핑합니다.
3. **동시성 제어, 멱등성 및 취소 대사 복구 (`module-api`)**:
   - `PaymentController`의 취소 엔드포인트에 `@Idempotent`를 적용해 중복 취소 요청을 차단합니다.
   - `ReconciliationScheduler`는 10초 이상 `CANCELLING` 상태에 머문 건을 조회해 PG 상태가 `CANCELLED`/`NOT_FOUND`이면 `completeCancel`, `SUCCESS`이면 `failCancel`을 호출해 자동으로 정합성을 복구합니다.

---

## 3. 결과 및 영향 (Consequences)
- **장점**:
  - 결제 승인과 취소 모두 외부 PG I/O 동안 DB 커넥션을 점유하지 않는 2단계 아키텍처로 통일되었습니다.
  - PG 취소 직후 프로세스 장애가 발생해도 `CANCELLING` 상태와 대사 스케줄러(`ReconciliationScheduler`)를 통해 환불 누락이나 오환불 없이 최종 일관성을 보장합니다.
- **단점 및 고려사항**:
  - PG 취소 응답 타임아웃으로 `failCancel`이 즉시 호출되었으나 실제로는 PG 측에서 취소가 완료된 특수 케이스를 완전히 차단하려면, 추후 타임아웃(미확정 예외)과 명시적 거절(확정 실패)을 구분해 미확정 예외 시 `CANCELLING`을 유지하고 대사에 위임하는 고도화가 필요합니다.
