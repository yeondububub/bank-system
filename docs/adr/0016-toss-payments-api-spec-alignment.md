# ADR-0016: 토스페이먼츠 스타일 결제 API 스펙 정렬 (`paymentKey`, `confirm`)

- **상태(Status)**: Accepted
- **영향 범위**: `module-common`, `module-domain`, `module-infra`, `module-api`

---

## 1. 배경 (Context)
기존 결제 API는 `orderId`만으로 생성(`POST /api/v1/payments`) 및 승인(`POST /api/v1/payments/{orderId}/approve`)을 처리하는 단순한 구조였습니다.
향후 카드 결제(Phase C) 및 토스페이먼츠 SDK 스타일 결제창(Phase D)을 자연스럽게 연동하려면, 실무 PG 표준과 동일한 식별자(`paymentKey`), 결제 수단(`method`), 주문명(`orderName`), 승인 시각(`approvedAt`), 그리고 **클라이언트 리다이렉트 파라미터 위변조를 서버에서 검증하는 승인 확정(`POST /api/v1/payments/confirm`)** 엔드포인트가 필요했습니다.

---

## 2. 결정 사항 (Decision)
기존 API(`POST /api/v1/payments/{orderId}/approve`)의 하위 호환성을 유지하면서 토스페이먼츠 표준 스펙을 도메인·영속성·API 계층에 통합합니다.

1. **도메인 및 영속성 모델 확장 (`module-domain`, `module-infra`)**:
   - `PaymentMethod` 열거형(`ACCOUNT`, `CARD`)을 도입해 향후 결제 수단별 전략 분리의 기반을 마련합니다.
   - `Payment` 및 `PaymentJpaEntity`에 `paymentKey` (`pay_<uuid>`, unique), `orderName`, `method`, `approvedAt` 필드를 추가합니다.
   - `Payment.approve()` 실행 시 `approvedAt`을 기록하고, `Payment.verifyConfirmRequest(paymentKey, amount)`에서 키·금액 일치 여부를 검증합니다.
2. **서버 사이드 금액 위변조 검증 (`POST /api/v1/payments/confirm`)**:
   - `PaymentConfirmRequest(paymentKey, orderId, amount)`를 받아 분산 락(`LOCK:ORDER:{orderId}`) 및 멱등성(`@Idempotent`) 보호 하에 승인 흐름을 실행합니다.
   - 계좌 출금 및 PG 호출 이전에 DB에 저장된 주문 정보와 `paymentKey`, `amount`를 대조하며, 불일치 시 `400 PAYMENT_KEY_MISMATCH` 또는 `400 PAYMENT_AMOUNT_MISMATCH`를 즉시 반환합니다.
3. **결제 단건 조회 (`GET /api/v1/payments/{paymentKey}`)**:
   - `paymentKey`로 결제 상세 정보를 조회하되, BOLA 방어를 위해 본인(`buyerId == loginUser.userId`) 또는 관리자(`ADMIN`)만 조회할 수 있도록 검증합니다.

---

## 3. 결과 및 영향 (Consequences)
- **장점**:
  - 프론트엔드 SDK(Phase D)에서 `requestPayment()` → `successUrl?paymentKey=...&orderId=...&amount=...` → `POST /api/v1/payments/confirm`으로 이어지는 토스페이먼츠 표준 흐름을 그대로 구현할 수 있습니다.
  - 클라이언트 쿼리 파라미터 조작으로 결제 금액을 낮추는 위변조 공격을 계좌 출금 전에 원천 차단합니다.
- **단점 및 고려사항**:
  - 기존 DB 스키마(`payments` 테이블)에 `NOT NULL` 컬럼(`payment_key`, `order_name`, `method`)이 추가되므로, 기존 데이터가 존재하는 환경에서는 마이그레이션 스크립트(Flyway/Liquibase)로 기본값을 채운 뒤 제약조건을 적용해야 합니다.
  - 부분 취소(`cancelAmount`, `balanceAmount`, `PARTIAL_CANCELLED`)는 다음 단계(Phase B-2)에서 이어서 확장합니다.
