# Notebook Hub

> 노트·북마크를 저장하면 비동기로 태깅·요약하는 **이벤트 드리븐 백엔드**.
> 메시지 중복·유실·부분 실패 상황에서도 데이터가 어긋나지 않는 구조를 목표로,
> 신뢰성 패턴과 관측(Observability) 스택을 직접 구현하며 검증하는 개인 프로젝트입니다.
>
> **Stack**: Java 21 · Spring Boot 3 · Spring Kafka · PostgreSQL · Redis · Docker · Testcontainers · Prometheus / Grafana / Loki

---

## 아키텍처

```
[Client]
   │  REST  (분산 Rate Limit: Bucket4j + Redis, 60req/min, 초과 시 429 + Retry-After)
   ▼
note-api (Spring Boot, :8081)
   │  DB 저장 → 트랜잭션 커밋 후 이벤트 발행 (AFTER_COMMIT — 유령 이벤트 방지)
   ▼
Kafka  note.events (partitions=3)
   │        └─ 처리 실패 시: 재시도 토픽(지수 백오프 500ms→1s) → DLQ (note.events.dlq)
   ▼
enrich-worker (Spring Boot, :8082)
   │  멱등 처리(processed_events UPSERT) → 태그 추출·요약 → note-api 캐시 evict
   ▼
PostgreSQL

관측: 두 앱 → Micrometer → Prometheus(:9090) ─ Grafana(:3000, 대시보드 as code)
      두 앱 → loki4j → Loki(:3100) ─ Grafana 로그 드릴다운
```

## 전체 프로세스

### 1) 노트 저장 → 비동기 enrichment (쓰기 흐름)

사용자는 **5번에서 응답을 받고 끝**이다. 태그 추출·요약은 Kafka 뒤의 enrich-worker가
백그라운드에서 처리한다 — API 응답 속도와 후처리 부하를 분리하는 것이 이 구조의 목적.

```mermaid
sequenceDiagram
    autonumber
    actor C as 클라이언트
    participant API as note-api (:8081)
    participant R as Redis
    participant PG as PostgreSQL
    participant K as Kafka (note.events)
    participant W as enrich-worker (:8082)

    C->>API: POST /api/notes
    API->>R: Rate Limit 토큰 차감 (60req/분, 초과 시 429)
    API->>PG: INSERT notes (트랜잭션)
    Note over API,PG: 트랜잭션 커밋 확정 — 이 전에는 절대 발행하지 않음
    API-->>C: 201 Created (사용자 입장에서는 여기서 끝)
    API--)K: NoteCreated 이벤트 발행 (AFTER_COMMIT, 비동기)
    K--)W: 이벤트 전달 (컨슈머 그룹이 구독)
    W->>PG: 처리 이력 조회 (processed_events)
    alt 이미 처리한 이벤트 (중복 전달)
        W->>W: 스킵 — 멱등성 보장
    else 처음 보는 이벤트
        W->>PG: 노트 read-back → 태그 추출·요약 UPDATE
        W->>R: note-api 캐시 evict (구버전 캐시 제거)
        W->>PG: 처리 완료 마킹 (INSERT ... ON CONFLICT DO NOTHING)
    end
```

- **6번이 커밋 뒤에 오는 이유**: 커밋 전에 발행하면 롤백 시 "DB엔 없는데 이벤트만 나간" 유령 이벤트가 생긴다.
- **8번 중복 체크가 필요한 이유**: Kafka는 at-least-once 전달이라 같은 메시지가 두 번 올 수 있다.
- **13번 마킹이 마지막인 이유**: 처리 전에 마킹하면, 처리 실패 후 재시도가 "이미 처리됨"으로 스킵되어 유실된다.

### 2) 처리 실패 시 — 재시도와 DLQ

일시 장애는 재시도로 흡수하고, 끝내 실패한 메시지는 DLQ(Dead Letter Queue)로 격리해
노트를 FAILED로 마킹한다 — 실패가 조용히 사라지지 않는다.

```mermaid
flowchart LR
    A["note.events"] -->|처리 실패| B["note.events-retry-0<br/>500ms 뒤 재시도"]
    B -->|또 실패| C["note.events-retry-1<br/>1s 뒤 재시도"]
    C -->|또 실패| D["note.events.dlq<br/>(DLQ)"]
    D --> E["@DltHandler<br/>노트 FAILED 마킹<br/>+ enrich.dlt 메트릭"]
    A -->|성공| OK["정상 처리"]
    B -->|성공| OK
    C -->|성공| OK
```

### 3) 노트 조회 — Cache-Aside (읽기 흐름)

```mermaid
sequenceDiagram
    autonumber
    actor C as 클라이언트
    participant API as note-api
    participant R as Redis
    participant PG as PostgreSQL

    C->>API: GET /api/notes/{id}
    API->>R: 캐시 조회 — 키에 ownerId 포함 (남의 캐시 히트로 소유권 검증 우회 차단)
    alt 캐시 히트
        R-->>API: 캐싱된 DTO (DB 안 감)
    else 캐시 미스 (Redis 장애 시에도 미스로 강등)
        API->>PG: SELECT + 소유권 검증
        API->>R: DTO 캐싱 (TTL)
    end
    API-->>C: 200 OK
```

## 진행 상황 (6주 로드맵)

| 주차 | 작업 | 상태 |
|---|---|---|
| W1 | Spring Boot 기초 + Note CRUD + Testcontainers | ✅ 완료 |
| W2 | Kafka 발행/구독 + 멱등성 + DLQ | ✅ 완료 |
| W3 | Redis 캐시 + Rate Limit + Enrichment 파이프라인 | ✅ 완료 |
| W4 | 관측 스택 (Prometheus + Grafana + Loki, 커스텀 계측) | ✅ 완료 |
| W5 | ops-agent Harness (Python — Tool Registry, Permission Layer, Context, Audit) | ✅ 완료 (단위 테스트 35건 PASS) |
| W6 | ops-agent Loop (Observe-Think-Act-Evaluate) + 시연 | ⬜ 진행 예정 |

## 핵심 설계 포인트

**1. dual-write 불일치 차단 — 트랜잭션 커밋 후 발행**
DB 저장과 Kafka 발행이 따로 실패하면 두 저장소가 어긋난다.
`@TransactionalEventListener(AFTER_COMMIT)`으로 커밋이 확정된 뒤에만 발행해
"DB엔 없는데 이벤트만 나가는" 유령 이벤트를 차단했다.
(커밋 후 발행 자체가 실패하면 유실 가능 — 완전한 해법은 Transactional Outbox라는 한계 인지.)

**2. 멱등 컨슈머 — 같은 메시지가 두 번 와도 결과는 한 번**
`processed_events` 테이블에 `INSERT ... ON CONFLICT DO NOTHING`(JDBC UPSERT)으로 처리 여부를 원자적으로 마킹.
JPA `save()`(UPSERT 함정) → `persist()`(rollback-only 무한 retry) 시행착오를 거쳐 JDBC 방식으로 확정했다.
멱등 마킹은 **처리 성공 후**에 해야 재시도가 의미 있다는 순서 문제도 함께 잡았다.

**3. 재시도와 DLQ — 실패를 삼키지 않는다**
`@RetryableTopic` 지수 백오프(500ms→1s) 후에도 실패하면 DLQ로 보내고,
`@DltHandler`에서 해당 노트를 FAILED로 마킹해 실패가 조용히 사라지지 않게 했다.

**4. 캐시는 성능 장치이자 보안 경계**
Redis Cache-Aside(DTO 캐싱)에서 캐시 키에 `ownerId`를 포함 — 캐시 히트가 소유권 검증을
우회하는 문제를 차단. `transactionAware()`로 커밋 전 evict 레이스를 막고,
`CacheErrorHandler`로 Redis 장애 시 캐시 미스로 강등(서비스는 계속 동작).

**5. 관측 — 대시보드까지 코드로**
커스텀 메트릭(`ratelimit.rejected`, `enrich.dlt{type}`, `cache.error{op}`, `kafka.publish{result}`)을 계측하되
사용자/IP 같은 고카디널리티 값은 라벨에서 배제. Grafana 데이터소스·대시보드(13패널)를
프로비저닝 파일로 관리해 `docker compose up`만으로 동일한 관측 환경이 재현된다.

**6. 통합 테스트는 실제 컨테이너로**
Testcontainers로 PostgreSQL·Kafka·Redis를 실컨테이너로 띄워 검증 —
캐시 히트 증명(DB 행 삭제 후에도 200), 소유자 격리, 429 응답, DLQ 라우팅 등.

**7. 오류 응답 표준화**
RFC 9457 `ProblemDetail` 기반 글로벌 예외 처리(404/400/429/500)로 오류 포맷을 통일.

**8. AI Agent Harness — LLM의 도구 호출은 신뢰할 수 없는 입력**
ops-agent는 SDK의 자동 루프 대신 Harness를 직접 구현 — Tool Registry(명세·구현 분리),
Permission Layer(read-only는 auto, 상태 변경은 사람 승인), Tool Executor(timeout·retry,
실행 오류를 예외가 아닌 `tool_result`로 반환해 Agent의 자가 교정 유도), Audit Log(모든
결정을 JSONL 기록). `explain_query`는 SELECT-only 검증 + 무조건 rollback 이중 방어.

## 모듈 구조

```
notebook-hub/
├── docker/           # postgres · redis · kafka(KRaft) · kafka-ui · prometheus · grafana · loki
├── common/           # 모듈 간 공유 — 이벤트 스키마, 캐시 키
├── note-api/         # 사용자 대면 REST API (:8081)
├── enrich-worker/    # Kafka 컨슈머 — 태그 추출·요약 (:8082)
└── ops-agent/        # Python 운영 에이전트 — LLM Harness 직접 구현 (W6: Agent Loop 예정)
```

## 실행 방법

```bash
# 1) 인프라 (컨테이너 7개)
cd docker && docker compose up -d && docker compose ps

# 2) 앱 (각각 별도 터미널)
./gradlew :note-api:bootRun
./gradlew :enrich-worker:bootRun
```

- Swagger UI: http://localhost:8081/swagger-ui.html
- Grafana: http://localhost:3000 — "Notebook Hub — 관측 대시보드" 자동 로드
- Prometheus: http://localhost:9090 · Kafka UI: http://localhost:8080

```bash
# 테스트 (Docker 필요 — Testcontainers)
./gradlew test

# ops-agent (Python — uv 필요)
cd ops-agent
uv run pytest                    # 하네스 단위 테스트
uv run python -m ops_agent.smoke # 실제 인프라 대상 도구 스모크 체크
```
