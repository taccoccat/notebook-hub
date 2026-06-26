# Notebook Hub

> 노트/북마크/하이라이트 관리 + 이벤트 드리븐 백엔드 + AI Agent 운영 자동화
>
> **학습 목적**: Spring Boot 3 · Kafka · Redis · 관측 스택 · Claude Agent Harness/Loop

---

## 아키텍처 (목표)

```
[Client] → note-api (Spring) → Kafka → enrich-worker (Spring) → Postgres
                ↓
              Redis (cache + rate limit)
                ↓
          Prometheus + Grafana + Loki
                ↓
          ops-agent (Python + Claude Agent SDK)
```

## 진행 상황

- [x] **Day 1**: 폴더 구조 + docker-compose + note-api 부트스트랩 + Note 엔티티
- [ ] **W1 잔여**: Note CRUD REST API + Spring Security
- [ ] W2: Kafka 발행/구독 + DLQ
- [ ] W3: Redis 캐시 + enrich-worker
- [ ] W4: 관측 스택
- [ ] W5: ops-agent Harness
- [ ] W6: ops-agent Loop + 시연

## 빠른 실행 (Day 1)

### 1) 인프라 기동

```bash
cd docker
docker compose up -d postgres redis kafka kafka-ui
docker compose ps  # 모두 healthy 인지 확인
```

확인:
- Postgres: `psql -h localhost -U notebook -d notebook` (pw: notebook)
- Kafka UI: http://localhost:8080

### 2) note-api 실행

```bash
cd note-api
./gradlew bootRun
```

> ⚠️ Gradle wrapper(`gradlew`)는 아직 없습니다. 최초 실행은 로컬 Gradle 또는
> `gradle wrapper --gradle-version 8.10` 으로 wrapper를 먼저 생성하세요.

확인:
- 헬스 체크: http://localhost:8081/actuator/health
- Swagger UI: http://localhost:8081/swagger-ui.html

### 3) 종료

```bash
cd docker
docker compose down       # 컨테이너 종료
docker compose down -v    # 볼륨까지 삭제 (DB 초기화)
```

## 디렉토리 구조

```
notebook-hub/
├── docker/
│   └── docker-compose.yml      # postgres + redis + kafka + kafka-ui
├── note-api/                   # Spring Boot 3 (Java 21) — 사용자 대면 API
│   ├── build.gradle.kts
│   ├── settings.gradle.kts
│   └── src/main/
│       ├── java/com/notebookhub/noteapi/
│       │   ├── NoteApiApplication.java
│       │   ├── config/         # @EnableJpaAuditing 등
│       │   ├── domain/         # Note, NoteType, EnrichmentStatus
│       │   ├── repository/     # NoteRepository
│       │   └── api/            # (W1 잔여) Controller
│       └── resources/
│           ├── application.yml
│           └── db/migration/   # Flyway
│               └── V1__init_notes.sql
├── enrich-worker/              # (W3에서 시작) Spring Boot Kafka Consumer
├── ops-agent/                  # (W5에서 시작) Python + Claude Agent SDK
└── common/                     # (필요 시) 공유 이벤트 스키마
```

## 다음 작업 (W1 잔여)

1. `NoteController` + DTO (Create/Get/List/Update/Delete)
2. 글로벌 예외 핸들러
3. Testcontainers 통합 테스트 (Postgres)
4. Spring Security 최소 설정 (W2에서 JWT로 확장)
