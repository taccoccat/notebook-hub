# 세션 인계 노트 (Handoff)

> 새 Claude 세션이 이 프로젝트 작업을 이어받을 때 먼저 읽는 문서.

## 지금 상태 (가장 먼저 보기)

- GitHub: https://github.com/taccoccat/notebook-hub (private) — **erinleeme/notebook-hub는 폐기, 더 이상 쓰지 않음** (2026-08-10 사용자 지시. 로컬 remote도 제거됨. push 전 `gh auth status`로 활성 계정이 taccoccat인지 확인)
- 직전까지 한 일: **W5 ops-agent Harness 완료 (Task #24~#28).** Python 3.13 + uv + ruff + pyright 셋업, Tool Registry(5종 read-only 도구), Permission Layer(auto/ask + CLI approver 주입), Tool Executor(timeout·retry·감사 래핑), Context Manager(토큰 추적·쌍 단위 trim), Audit Log(JSONL). 단위 테스트 35건 PASS, ruff/pyright 클린, 실제 인프라 대상 스모크 체크(`uv run python -m ops_agent.smoke`) 5종 도구 전부 동작 확인.
- **다음에 할 일: W6 진입 — Agent Loop (Observe-Think-Act-Evaluate), 종료 조건 5종, Write 도구 3종(replay_dlq/restart_consumer/invalidate_cache, permission=ask), 시나리오 2종 시연.** Loop는 anthropic SDK Messages API 수동 루프로 구현(설계서 4.3.2 의사코드 참고). ANTHROPIC_API_KEY 환경변수 필요. 또는 블로그 글 작성.
- 시스템 상태: Colima 떠있음. docker-compose 컨테이너 **7개** healthy (기존 4 + prometheus/grafana/loki). 두 앱은 compose 밖 로컬 bootRun. Kafka 토픽: `note.events`(partitions=3), retry 2개, `note.events.dlq`, `note.dlq`(미사용). Postgres 스키마: `public` (notes), `enrich_worker` (processed_events).
- **관측 스택 접속**: Grafana http://localhost:3000 (익명 Admin, 로그인 불필요), Prometheus http://localhost:9090, Loki http://localhost:3100. 대시보드 "Notebook Hub — 관측 대시보드"는 프로비저닝 자동 로드.
- ⚠️ **로컬 Redis 포트 충돌**: homebrew redis-server가 127.0.0.1:6379를 선점 중이라 로컬 bootRun 시 앱은 **nh-redis(compose)가 아니라 brew Redis**에 붙음. 기능상 문제는 없으나 redis-cli로 확인할 때 헷갈림. 정리하려면 `brew services stop redis` (단, 다른 프로젝트가 쓰는지 사용자 확인 필요 — 임의로 끄지 말 것). 테스트는 Testcontainers Redis라 무관.
- ⚠️ **W4에서 겪은 함정 3가지 (재발 주의)**:
  1. **Colima 포트포워딩 지연**: compose에 새 포트를 추가하면 Colima의 호스트↔VM SSH 포워딩 터널이 신규 포트를 실시간으로 못 잡을 때가 있음(컨테이너는 healthy인데 호스트에서 CLOSED). 컨테이너 재생성으로도 안 됨 → `colima restart` 후 `docker compose up -d`로 전체 재기동해야 잡힘. (restart 시 컨테이너는 restart 정책이 없어 Exited 되므로 up 재실행 필요.)
  2. **loki4j 1.5.2 설정 스키마**: 웹 문서/블로그와 다름. 실제는 `<format>` 안에 `<label><pattern>`(단수)·`<message><pattern>`, 배치는 appender 직속 `<batchTimeoutMs>`. `<labels>`(복수)·`<structuredMetadata>`는 이 버전에 **없음**(무시됨). jar의 setter를 `javap`로 봐서 확정함.
  3. **loki4j 배치 flush 60초**: 기본 `batchTimeoutMs=60000`. 로그가 적으면 최대 60초 뒤에야 Loki에 push됨. "로그가 안 들어온다"고 착각 주의 — 기다리거나 `<batchTimeoutMs>` 축소.

## 진행 상태 (Task 목록 기준)

- ✅ #1 docker compose up + bootRun 실행 확인
- ✅ #2 NoteController + DTO + Bean Validation
- ✅ #3 NoteService 도메인 예외(`NoteNotFoundException`) — commit `6d65ccf`
- ✅ #4 글로벌 예외 핸들러 `@RestControllerAdvice` + RFC 9457 `ProblemDetail` (5개 핸들러: NotFound/Validation/MissingHeader/TypeMismatch/MalformedBody + 500 fallback) — commit `6d65ccf`
- ✅ #5 Testcontainers 통합 테스트 — `NoteApiIntegrationTest` 3건 PASSED (crud_lifecycle / get_returns_404_problem_detail_for_other_owner / create_returns_400_problem_detail_when_title_blank). **막힘의 진짜 원인**은 Docker Desktop의 소켓 문제가 아니라 testcontainers 1.20.x가 shading한 docker-java가 신버전 Docker 엔진과 호환 안 되는 회귀였음. 1.21.4로 올려서 해결. Colima 전환은 부수 효과(운영 Linux와 환경 동일화)로 유지.
- ✅ #6 Spring Security 최소 설정 — `SecurityConfig` Bean, CSRF/formLogin/httpBasic disable, stateless, `anyRequest().permitAll()`. Actuator/Swagger/v3-api-docs/Note CRUD/예외 핸들러 모두 정상 동작 확인. commit `4ac10b6`
- ✅ #7 Kafka 인프라 확인 (KRaft) — auto-create=false로 변경, 명시적 토픽 관리 정책. commit `10cdf9d`
- ✅ #8 Spring Kafka Producer — sealed `NoteEvent` + 3종 record, `@TransactionalEventListener(AFTER_COMMIT)` 패턴으로 유령 이벤트 방지. commit 후 Kafka 실패 유실은 outbox 필요 — **한계 인지**. commit `96b52fe`
- ✅ #9 enrich-worker 모듈 + `@KafkaListener` — Gradle 멀티모듈 재구성(`common` 모듈 추출), sealed switch로 이벤트 dispatch. commit `3c658b1`, `02b80bc`
- ✅ #10 멱등성 (`processed_events`) — `INSERT ... ON CONFLICT DO NOTHING` 방식. JPA `save()`(UPSERT 함정) → `persist()`(rollback-only 무한 retry) → JDBC UPSERT 순으로 3번 재설계함. commit `866f61f`
- ✅ #11 `@RetryableTopic` + DLQ — 500ms→1s 지수 백오프, `note.events.dlq`로 라우팅, `@DltHandler`. Consumer 앱에도 producer 설정 필요함을 배움. 멱등성 마킹 순서를 처리 후로 뒤집어야 재시도가 의미 있음을 배움. commit `23f04d4`
- ✅ #12 Testcontainers Kafka 통합 테스트 — note-api 3건 + enrich-worker 3건. Testcontainers 1.21.4 필요 (Colima Docker API), `@ServiceConnection` 대신 `@DynamicPropertySource`. commit `a763fd1`
- ✅ #13 Redis Cache-Aside — DTO 캐싱(detached 엔티티 함정 회피), 캐시 키에 ownerId 포함(히트가 소유권 검증 우회하는 보안 문제), `transactionAware()`(커밋 전 evict 레이스), `CacheErrorHandler`(Redis 장애 → 미스 강등). commit `b99a72e`
- ✅ #14 Bucket4j Rate Limit — Redis 백엔드 분산 토큰 버킷, 사용자당 60/분, fail-open, 429 ProblemDetail + Retry-After. commit `cbe70e7`
- ✅ #15 Enrichment 로직 — thin event + DB read-back, 빈도 태그 top5(union, 결정적 정렬=멱등), 3문장/200자 요약, `common/CacheKeys`로 워커가 note-api 캐시 evict, DLT 시 FAILED 마킹. commit `b3a199c`
- ✅ #16 캐시·Rate Limit 통합 테스트 — Testcontainers Redis, 캐시 히트 증명(DB 행 삭제 후 200), evict/소유자 격리/read-your-write/429. `RateLimitConfig`를 `RedisConnectionDetails` 기반으로 수정(@ServiceConnection 호환). commit `8d64b7e`
- ✅ #17 관측 인프라 컨테이너 — compose에 prometheus(9090)/loki(3100)/grafana(3000). prometheus.yml이 `host.docker.internal`로 호스트 bootRun 앱 스크레이핑(prometheus에 `extra_hosts: host-gateway` 필수 — Colima/Mac). Grafana 프로비저닝(datasource + dashboard as code), loki 단일바이너리. commit `6d49684`
- ✅ #18 메트릭 노출 — 두 모듈에 `micrometer-registry-prometheus`, actuator exposure에 `prometheus` + `management.metrics.tags.application` 공통 태그. **enrich-worker에 `spring-boot-starter-web` 추가**(기존 web 없어 8082 미서빙 — pull 모델엔 HTTP 엔드포인트 필수). 두 타겟 up=1. commit `76f5df0`
- ✅ #19 커스텀 계측 1순위 — `ratelimit.rejected`/`ratelimit.fail_open`(RateLimitFilter, 생성자에서 Counter 미리 생성 재사용), `enrich.dlt{type}`(NoteEventConsumer @DltHandler, typeOf helper 추출). 카디널리티 함정: clientKey(user/IP)는 태그 금지. 검증: 429 22건→rejected=22 일치. commit `8ad3e75`
- ✅ #20 커스텀 계측 2순위 — `cache.error{op}`(CacheConfig errorHandler 클로저 캡처, op 4종), `RedisCacheManager.enableStatistics()`→`cache_gets_total{result=hit|miss}` 자동, `kafka.publish{result,type}`(NoteEventPublisher whenComplete). 자동 cache.gets vs 수동 cache.error는 상호보완(후자는 장애 강등 미스 구분). commit `b1f6544`
- ✅ #21 로그 → Loki — `loki-logback-appender:1.5.2`, logback-spring.xml(`<format><label>/<message>`, 라벨은 app/host/level만, traceId는 본문 — 1.5.2 structuredMetadata 미지원). logback-test.xml로 테스트 시 LOKI 배제. 검증: Loki에 app별 로그 수집, DLT ERROR 로그 드릴다운. commit `c663f34`
- ✅ #22 Grafana 대시보드 as code — notebook-hub.json(5섹션 13패널: HTTP/RateLimit/캐시/Kafka/Loki로그). datasources.yml에 고정 uid(prometheus/loki)로 재현성. 프로비저닝 자동 로드, 모든 Prometheus 패널 쿼리 데이터 반환. commit `01f5e96`
- ⬜ #23 3순위 계측(enrich.duplicate/enrich Timer) — **선택, 스킵.** 서사 기여도 낮고 핵심 검증 완료. 나중에 원하면 추가.
- ✅ #24 ops-agent Python 셋업 — uv + Python 3.13(uv 관리 다운로드, homebrew는 3.14뿐이라 confluent-kafka 휠 호환 위해 3.13 핀) + ruff + pyright + hatchling src 레이아웃. 의존성: anthropic, httpx, confluent-kafka, psycopg[binary].
- ✅ #25 Tool Registry — `harness/registry.py`. ToolSpec(name/description/input_schema/permission/handler), 중복 등록 거부, `to_api_tools()`는 명세만 직렬화(handler·permission 누출 방지). 도구 description에 "언제 호출할지"를 명시(should-call rate 개선 포인트).
- ✅ #26 Permission Layer — `harness/permission.py`. auto/ask 분기, approver 콜백 주입(기본 CLI y/N 프롬프트, 테스트는 mock). 거부는 Decision으로 이유까지 반환 — W6 종료 조건 3(사람 거부)의 근거.
- ✅ #27 Tool Executor + Audit Log — `harness/executor.py`, `harness/audit.py`. 실행 오류를 예외가 아닌 is_error tool_result로 반환(Agent 자가 교정 유도), timeout은 재시도 금지·TransientToolError만 백오프 재시도, 모든 결정·호출을 JSONL로 기록(ensure_ascii=False로 사람이 읽게).
- ✅ #28 Context Manager + 도구 5종 + 테스트 — `harness/context.py`(usage 누적, trim은 2개 단위 제거로 tool_use/tool_result 쌍 보존 — 쌍 깨지면 API 400), read_metric/query_log/get_consumer_lag/list_dlq_messages/explain_query. 단위 테스트 35건(도구는 httpx.MockTransport, Kafka/PG는 가드 로직만). 스모크 체크로 실제 인프라 검증 완료.

## 프로젝트 한 줄 요약

학습용 사이드 프로젝트. **Spring Boot 3 + Kafka + PostgreSQL + Redis + Claude Agent SDK**.
백엔드 4년차(FastAPI/AWS 위주) 개발자의 갭(Java/Spring·Kafka·MSA·관측·AI Agent) 보강이 목적.

전체 설계서: `~/Desktop/claude-lab/egg/사이드프로젝트_설계서.md`
사용자 이력 컨텍스트: `~/Desktop/claude-lab/egg/{이력서,경력기술서,자기소개서}.md`

## 6주 로드맵

| 주차 | 작업 | 상태 |
|---|---|---|
| W1 | Spring Boot 기초 + Note CRUD + Testcontainers | ✅ 완료 |
| W2 | Kafka 발행/구독 + 멱등성 + DLQ | ✅ 완료 (통합 테스트 9건 PASS) |
| W3 | Redis 캐시 + Rate Limit + Enrichment | ✅ 완료 (테스트 25건 PASS) |
| W4 | 관측 스택 (Prometheus + Grafana + Loki) | ✅ 완료 (Task #17~#22, #23 선택 스킵) |
| W5 | ops-agent Harness (Tool Registry, Permission Layer) | ✅ 완료 (Task #24~#28, 테스트 35건 PASS) |
| W6 | ops-agent Loop (Observe-Think-Act-Evaluate) + 시연 | ⬜ |

## W5에서 짚어둔 것 (W6 참고)

- **Harness는 SDK tool runner 안 쓰고 직접 구현** — 학습 목표(이력서 차별화)가 "직접 설계"라서. W6 Loop도 Messages API 수동 루프(`while stop_reason == "tool_use"`)로 간다.
- **explain_query 안전장치**: EXPLAIN ANALYZE는 쿼리를 실제 실행함 → SELECT 단일문 검증 + 트랜잭션 rollback 이중 방어. Write 도구 아님에도 위험한 read 도구가 있다는 학습 포인트.
- **confluent-kafka IPv6 노이즈**: localhost가 ::1로도 풀려서 접속 실패 로그가 찍힘 → `broker.address.family: v4`로 해결.
- **DLQ 미리보기는 임시 그룹**: `ops-agent-peek-<uuid>` + auto.commit=False라 실 컨슈머 그룹 오프셋에 영향 없음.
- **모델 설정**: `OPS_AGENT_MODEL` 환경변수, 기본 claude-sonnet-4-6(설계서 기준). W6에서 비용/성능 보고 조정.
- 현재 DLQ(note.events.dlq)는 비어 있음(retention으로 소멸 추정). W6 시연 때 title에 "FAIL" 포함 노트 생성으로 DLT 재현 가능(NoteEventConsumer의 simulated failure).

## Day 1 완료 산출물

```
notebook-hub/
├── .gitignore
├── README.md
├── HANDOFF.md                                            ← 이 파일
├── docker/docker-compose.yml                             ← postgres + redis + kafka(KRaft) + kafka-ui
└── note-api/
    ├── build.gradle.kts                                  ← Spring Boot 3.3, Java 21, JPA, Flyway, springdoc, Testcontainers
    ├── settings.gradle.kts
    └── src/main/
        ├── java/com/notebookhub/noteapi/
        │   ├── NoteApiApplication.java
        │   ├── config/JpaConfig.java                     ← @EnableJpaAuditing
        │   ├── domain/{Note, NoteType, EnrichmentStatus}.java
        │   └── repository/NoteRepository.java
        └── resources/
            ├── application.yml                            ← port 8081, Postgres, Flyway, Actuator, Swagger
            └── db/migration/V1__init_notes.sql           ← notes + note_tags
```

git init만 했고 아직 commit 전.

## W1 잔여 작업

전부 완료. W2 시작.

## W2 진입 시 참고

- **Docker 런타임**: Colima 사용. 컴퓨터 켜면 `colima start` 한 번. 끄려면 `colima stop`.
- **Testcontainers 버전 핀**: `extra["testcontainers.version"] = "1.21.4"` (Spring Boot의 1.19.8 default override). 다음 Boot 업그레이드 시 testcontainers default가 최신화되면 제거 검토.
- **build.gradle.kts의 Test 태스크**: Colima/Docker Desktop 소켓 자동 감지 블록 들어있음. CI(소켓 없으면)에서는 if 분기 안 타고 표준 경로(`/var/run/docker.sock`)로 동작.

## 학습 컨텍스트 (다음 세션 참고)

직전 세션에서 사용자와 다음 3가지 개념 복습 끝:
- **더티 체킹**: `@Transactional`이 영속성 컨텍스트 수명 연장 → 자동 UPDATE
- **N+1**: EAGER 함정 + JOIN FETCH 해결책 (LAZY 기본 + 명시적 JOIN FETCH 패턴)
- **방어적 복사**: `Set.copyOf()` → PersistentSet 노출 차단 (캡슐화 + LazyInitializationException 방지)

→ 향후 작업 중 관련 개념 나오면 학습 포인트로 짚어주는 게 사용자가 좋아함.

## Task #2에서 짚어둔 잠재 리팩토링 포인트

- `@ElementCollection(fetch = FetchType.EAGER)` → 추후 LAZY + JOIN FETCH 명시로 리팩토링 후보 (W3쯤)
- `NoteRepository.search()`의 `OR :param = ''` 패턴은 PostgreSQL JDBC NULL 타입 추론 함정 회피 — 코드 보면 이상해 보이지만 의도된 것. 더 좋은 해결은 QueryDSL/Specification 도입 (W4쯤)
- `LEFT JOIN n.tags t`는 `LEFT JOIN FETCH`가 시니어급 — 현재는 search 결과 매핑 후 별도로 tags 로딩될 가능성 있음. Task #5 테스트로 검증 필요.

## W4에서 짚어둔 관측 후속 개선 포인트

- **hibernate SQL 로그가 Loki로 유입**: note-api `application.yml`의 `org.hibernate.SQL: DEBUG` / `org.hibernate.orm.jdbc.bind: TRACE`가 Loki에도 TRACE 로그로 쏟아짐(노이즈). 학습용이라 유지 중이나, 프로덕션이면 이 레벨을 INFO로 올리거나 LOKI appender에만 필터 적용 필요.
- **http_server_requests에 히스토그램 버킷 없음**: 현재 count/sum/max만 노출돼 대시보드 지연 패널이 평균(sum/count)만 씀. 진짜 p95/p99 원하면 `management.metrics.distribution.percentiles-histogram.http.server.requests: true` 추가(단 시계열 카디널리티 증가 트레이드오프).
- **traceId 미구현**: logback 라벨/본문에 `traceId=%mdc{traceId:-none}` 자리만 잡음. 실제 채우려면 `micrometer-tracing-bridge-brave` 추가 필요(분산 트레이싱, W5+ 후보). 지금은 항상 `none`.
- **enrich.duplicate / enrich Timer 미계측**(#23 스킵): 멱등성 중복률·enrich 처리 지연 대시보드 원하면 IdempotencyGuard/NoteEnricher에 계측 추가.

## 설계 결정 (이미 내린 것, 바꾸지 말 것)

- **W1은 단일 모듈**: Gradle 멀티 모듈 셋업 미루기. W3에서 enrich-worker 추가될 때 자연스럽게 분리.
- **port 8081**: 8080은 kafka-ui 사용 중.
- **Note는 정적 팩토리(`Note.create`)**: setter 남발 방지.
- **Tags는 `@ElementCollection`** (별도 테이블 `note_tags`): W1 단순화. 검색 성능 이슈 생기면 W3에서 별도 엔티티로 승격 검토.
- **DB는 PostgreSQL**: Oracle 고민했지만 dronesquare와 일관, 학습 속도 우선.
- **enrichment에 LLM 안 씀**: 핵심은 파이프라인 + Agent 운영 학습. enrich-worker는 간단한 빈도 기반 태그 추출 + truncate 요약.

## 사용자 컨텍스트 (대화 스타일)

- 한국어로 응답.
- 시니어 백엔드 개발자(4년차) — 기초 설명은 생략, 결정 근거와 트레이드오프 중심으로.
- 시간 낭비 매우 싫어함 — "이거 배워둬도 좋은가?" 같은 객관성 검증 질문 자주 함. 솔직히 답할 것.
- 사이드 프로젝트 목적은 **이력서·면접 어필** + **실제 학습** 둘 다.
- "회사 종속적인 도메인은 싫다" — Notebook Hub로 결정된 배경.
- AI Agent Harness/Loop 엔지니어링을 배우고 싶어 함 (W5-6 핵심).

## 참고 사항

- 작업 디렉토리는 `~/Desktop/notebook-hub`로 가정.
- 본인 다른 프로젝트 `~/Desktop/dronesquare/dronesquare-backend`는 FastAPI 모놀리식 + AWS — 본 프로젝트와 의도적으로 다른 스택.
- git 커밋 메시지에 `Co-Authored-By: Claude` 트레일러 절대 추가 금지 (사용자 글로벌 규칙).
