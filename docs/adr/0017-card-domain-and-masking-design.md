# ADR-0017: 카드 도메인 구축 및 민감정보 마스킹 설계

- **상태(Status)**: Accepted
- **영향 범위**: `module-common`, `module-domain`, `module-infra`, `module-api`

---

## 1. 배경 (Context)
기존 결제 파이프라인은 계좌(`Account`) 출금 기반 결제만 지원했습니다.
신용·체크카드 결제 수단을 추가하기 위해서는 카드 한도 관리, 유효기간 검증, 카드 식별자(`billingKey`) 발급, 그리고 카드 번호 원문(PAN)을 데이터베이스에 평문으로 저장하지 않는 보안 원칙을 반영한 독립된 카드 도메인이 필요했습니다.

---

## 2. 결정 사항 (Decision)
헥사고날 아키텍처의 기존 도메인 분할 규칙에 맞춰 `domain/card`, `infra/card` 패키지를 신설하고 다음 원칙을 적용합니다.

1. **카드 번호 원문 미저장 및 마스킹 강제 (`module-domain`)**:
   - `Card.maskCardNumber(rawNumber)`에서 15~16자리 숫자 형식을 검증한 뒤 앞 4자리와 뒤 4자리만 남긴 `1234-****-****-5678` 형태로 변환합니다.
   - 도메인 모델과 JPA 엔티티(`cards` 테이블)에는 마스킹된 번호(`maskedCardNumber`)와 고유 `billingKey`(`bill_<uuid>`)만 저장하여 원문 PAN 유출 위험을 제거합니다.
2. **한도·유효기간·상태 도메인 불변식 캡슐화**:
   - `Card.useLimit(amount)`에서 `ACTIVE` 상태, 유효기간(`YearMonth`) 만료 여부, 잔여 한도(`creditLimit - usedAmount`)를 검증한 뒤 사용 금액을 증가시킵니다.
   - 취소·환불 시에는 `Card.restoreLimit(amount)`로 사용 금액을 원복하며, 동시 결제 경합 방지를 위해 `CardRepository.findByIdWithLock` 비관적 쓰기 락을 제공합니다.
3. **소프트 삭제 및 BOLA 방어 (`module-api`)**:
   - `DELETE /api/v1/cards/{cardId}`는 과거 결제 이력 참조 무결성을 유지하기 위해 물리 삭제 대신 `CardStatus.DELETED`로 상태 전이하며, 본인 또는 관리자만 삭제할 수 있도록 소유권을 검증합니다.

---

## 3. 결과 및 영향 (Consequences)
- **장점**:
  - 카드 번호 원문을 저장하지 않으면서도 결제 수단 등록·조회·삭제 및 한도 동시성 제어 기반을 확보했습니다.
  - 다음 단계에서 `PaymentMethod.CARD` 결제 수단 전략과 Mock PG 카드 승인·할부 시뮬레이션을 자연스럽게 결합할 수 있습니다.
- **단점 및 고려사항**:
  - 실제 상용 PG 연동 시에는 서버가 카드 원문을 직접 수신하기보다 PG SDK가 클라이언트에서 직접 토큰(`billingKey`)을 발급받아 서버로 전달하는 방식(PCI-DSS SAQ-A)으로 전환하는 것이 바람직합니다.
