# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 개요

Mormi-BE는 경계선지능 아동을 위한 "teachable agent" 수학 앱 모르미의 Spring 백엔드입니다. 스택은 Java 21, Spring Boot 4, JPA, Flyway, PostgreSQL 16, Testcontainers이고 기본 브랜치는 `develop`입니다. 문서, 주석, PR 본문은 대부분 한국어입니다.

```
브라우저 → Next.js /api/be/* 프록시 (Mormi-FE, 서버 전용 BACKEND_ORIGIN)
        → Spring BE (Bearer 학습자 인증, DB 원장, 진행도, 보상)
        → FastAPI Mormi-AI (X-Mormi-Service-Key, TurnContract 반환)
```

## 책임 경계 (이 저장소 쪽)

- **Spring BE는** 인증, 학습자 식별, 동의 정책, 반복학습 원장, 카페·놀이동산 방문 진행도, 보상을 맡습니다. 문제, 정답, 힌트, 완료 판정 같은 교육 판단은 Mormi-AI가 합니다.
- AI의 `TurnContract`를 바꾸지 않고 FE에 그대로 전달합니다. AI가 생성한 문장은 믿지 않고 `completion.verified_facts`(와 `stage_completion_eligible` / `teach_reward_eligible`)만 사용합니다. AI가 발급한 `conversation_id`는 학습자의 세션이나 방문에 묶어 `dialogue_conversations`에 저장합니다.
- 아이 발화 원문은 Spring DB(`attempts.answer_meta`, `cafe_visit_stages.payload`)에 저장하지 않습니다. 원문은 AI로만 전달됩니다.
- 별노트는 AI → Spring 방향의 멱등 outbox 이벤트(`star_note_created`, `event_id` / `note_id` 기준)로 `/internal/**`에 들어옵니다.

## 명령

```bash
SPRING_PROFILES_ACTIVE=dev DB_HOST=localhost DB_PORT=5432 DB_NAME=mormi \
DB_USERNAME=mormi DB_PASSWORD=mormi \
MORMI_DIALOGUE_BASE_URL=http://localhost:8000 MORMI_DIALOGUE_SERVICE_KEY=change-me \
./gradlew bootRun                                  # GET /health, /swagger-ui

./gradlew test                                     # Docker 필요 (Testcontainers PostgreSQL)
./gradlew test --tests 'com.mormi.backend.dialogue.DialogueServiceTest'
./gradlew --no-daemon clean build                  # CI와 같은 명령
```

## 알아 둘 점

- 코드는 `src/main/java/com/mormi/backend/` 아래 도메인별 패키지로 나뉩니다. `dialogue`, `cafe`, `amusementpark`, `session`, `curriculum`, `starnote`, `observation`, `reward`, `report` 등이 있고, 패키지마다 controller, service, entity, DTO를 함께 둡니다.
- Jackson은 전역 `SNAKE_CASE`, `non_null`입니다. Hibernate는 `ddl-auto: validate`이므로 스키마를 바꿀 때마다 Flyway 마이그레이션 `src/main/resources/db/migration/V{N}__*.sql`을 새로 추가해야 합니다. `ls`는 사전순이라 V9가 마지막처럼 보입니다. 다음 번호는 `ls src/main/resources/db/migration | sort -V | tail -1`로 확인합니다.
- `ParkDialogueAiContractTest` 같은 테스트는 BE 요청 본문을 실제 Mormi-AI pydantic `SessionCreate` 스키마로 검증합니다. 옆 폴더 `../Mormi-AI` 체크아웃의 Python(`.venv-repro` 또는 `.venv`)을 실행하는 방식이고(`MORMI_AI_HOME`, `MORMI_AI_PYTHON`으로 지정 가능), 찾지 못하면 테스트를 건너뜁니다(abort). 이 검증을 실제로 돌리려면 Mormi-AI를 옆 폴더에 clone하고 venv를 만들어 두세요.
- `/internal/**`(AI 관찰·별노트 수신)는 공유 키 `MORMI_OBSERVATION_INGEST_KEY`로 보호됩니다. `MORMI_DIALOGUE_BASE_URL`이 비어 있으면 가르치기 보상이 지급되지 않습니다.
- CI(`.github/workflows/deploy.yml`)는 `develop` 대상 PR에서 빌드를 검증합니다. `develop`에 push하면 NCR → NCP로 배포됩니다(`docs/DEPLOYMENT.md`).

## 계약 문서

이 저장소의 API 목록은 `docs/API_LIST.md`입니다. AI 계약은 Mormi-AI의 `docs/API_SPEC.md`와 `docs/openapi.json`, FE가 기대하는 형태는 Mormi-FE의 `docs/backend-contract.md`에 있습니다. 요청이나 응답 형태를 바꾸면 다른 저장소의 사용처도 함께 확인하세요.
