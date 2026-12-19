# ADR-0018: 결제 수단 전략 패턴(ACCOUNT/CARD) 및 카드 결제 PG 연동 설계

- **상태(Status)**: Accepted
- **영향 범위**: `module-domain`, `module-infra`, `module-client`, `module-pg`, `module-api`

---

## 1. 배경 (Context)
기존 `PaymentTransactionService`는 계좌 출금(`Account.withdraw`)과 계좌 환불(`Account.deposit`) 로직이 서비스 메서드 내부에 직접 결합되어 있었습니다.
카드 결제(`PaymentMethod.CARD`)를 추가할 때 `if (method == CARD) ... else ...` 분기를 서비스 곳곳에 중복 작성하면 응집도가 떨어지고, 향후 간편결제·가상계좌 등 신규 수단 추가 시 기존 계좌 결제 로직을 수정해야 하는 위험이 있습니다.

---

## 2. 결정 사항 (Decision)
결제 수단별 자원 선점·보상·환불 책임을 전략 패턴(`PaymentMethodProcessor`)으로 분리하고, 외부 PG 카드 승인 경로를 확장합니다.

1. **결제 수단 전략 인터페이스 (`PaymentMethodProcessor`)**:
   - `reserve(payment)`, `releaseOnApprovalFail(payment)`, `refundOnCancel(payment, refundedAmount)` 3개 연산을 정의합니다.
   - `AccountPaymentProcessor`: 대표 계좌 비관적 락 조회, 잔액 출금/입금 및 `AccountTransaction` 원장 기록을 담당합니다.
   - `CardPaymentProcessor`: 카드 비관적 락 조회, 소유권 검증(`card.ownerId == payment.buyerId`), 한도 선점(`Card.useLimit`) 및 실패·취소 시 한도 복원(`Card.restoreLimit`)을 담당합니다.
2. **Payment 모델 확장 (`module-domain`, `module-infra`)**:
   - `Payment` 및 `PaymentJpaEntity`에 `cardId`, `installmentMonths`(0~12개월), `pgApprovalNumber` 필드를 추가해 결제 수단별 메타데이터와 승인번호를 영속화합니다.
3. **외부 PG 카드 승인 시뮬레이션 (`module-client`, `module-pg`)**:
   - `PgPort.payCard(orderId, amount, billingKey, installmentMonths)`와 `POST /v1/payments/card` 엔드포인트를 추가하고, `PgAdapter`에 `@CircuitBreaker`를 적용합니다.
   - Mock PG는 `billingKey` 형식과 할부 개월(0~12)을 검증한 뒤 8자리 카드 승인번호(`approvalNumber`)를 발급합니다.

---

## 3. 결과 및 영향 (Consequences)
- **장점**:
  - `PaymentTransactionService`가 구체적인 계좌·카드 영속성 로직에서 분리되어 결제 상태 머신과 이력·이벤트 발행이라는 본연의 책임에만 집중합니다.
  - 신규 결제 수단 추가 시 `PaymentMethodProcessor` 구현체만 추가하면 기존 승인·실패·부분 취소 파이프라인을 그대로 재사용할 수 있습니다(OCP 준수).
- **단점 및 고려사항**:
  - 카드 결제 승인 시 카드사 거래 내역(매출전표/할부 스케줄)을 별도 테이블로 관리해야 하는 요구가 생기면 `CardPaymentProcessor` 내부에서 카드 거래 원장 저장을 확장해야 합니다.
