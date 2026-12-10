# Mormi Backend

> 아이가 AI 동생 **모르미를 가르치며 기초 수학을 익히는 Learning-by-Teaching 서비스**의 백엔드입니다.

[![Java](https://img.shields.io/badge/Java-21-E76F00?logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0.7-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![CI/CD](https://github.com/flyai-y2s2/Mormi-BE/actions/workflows/deploy.yml/badge.svg?branch=develop)](https://github.com/flyai-y2s2/Mormi-BE/actions/workflows/deploy.yml)

Mormi-BE는 학생·교사 인증, 학습 기록, 진행도, 보상, 리포트를 관리하고 Mormi-AI와의 대화를 안전하게 중계합니다. 정오 판정과 보상·해금은 서버가 확정하며, 학습자의 자유 발화 원문은 일반 학습 DB에 저장하지 않습니다.

[API 목록](docs/API_LIST.md) · [ERD](docs/ERD.md) · [오류 코드](docs/ERROR_CODES.md) · [배포 가이드](docs/DEPLOYMENT.md)

## 주요 기능

| 영역 | 제공 기능 |
| --- | --- |
| 인증·권한 | 학생/교사 가입, 통합 로그인, 다중 기기 토큰, 역할 기반 접근 제어 |
| 학습자 | 프로필, 캐릭터 이름, 대화 저장 동의와 보존 정책 |
| 집 학습 | 반복 문제 시도, 오개념 기록, 가르치기 대화, 멱등 보상 정산 |
| 실생활 학습 | 카페·놀이동산 방문, 단계별 진행, 새로고침 복구 |
| AI 대화 | 대화 시작·응답 프록시, 대화 소유권 검증, 검증된 완료 사실 동기화 |
| 진행도·보상 | 테마 해금, 지갑·별·레벨, 보상 원장 관리 |
| 교사 기능 | 기관·학급·참여 번호 관리, 학급/개별 진단 리포트 |
| 학습 분석 | AI 관찰 이벤트 수집, 별노트, 과제 결과와 발화 근거 집계 |

## NCP 시스템 구성도

![모르미 NCP 파일럿 구성도. 공개 Application Load Balancer와 NAT Gateway, 사설 Web/WAS VM과 AI VM, 사설 PostgreSQL](docs/system-architecture.png)

사용자의 HTTPS 요청은 NCP Application Load Balancer에서 TLS를 종료한 뒤 사설 Web/WAS VM의 Nginx와 Next.js로 전달됩니다. Next.js는 같은 VM의 Spring Boot로 학습 API 요청을 보내고, Spring Boot는 사설망에서 별도 AI VM의 FastAPI를 호출합니다. BE와 AI는 PostgreSQL에서 각각의 데이터베이스를 사용합니다. [배포 가이드](docs/DEPLOYMENT.md#3-네트워크)

- Next.js의 `/api/be` 프록시를 거친 요청에서 Spring이 Bearer 토큰을 확인합니다. AI 호출에는 서버 전용 서비스 키와 학습자의 저장 동의 정책을 사용합니다.
- Spring은 AI가 발급한 `conversation_id`를 학습 세션이나 방문 기록에 연결하고, 대화 조회와 응답 요청에서 소유권을 확인합니다.
- 카페 진행도는 AI가 검증한 결과인 `completion.verified_facts`를 기준으로 갱신합니다. 가르치기 보상은 별도의 완료 조건을 확인해 세션당 한 번 지급합니다.

### 데이터 보호 원칙

- 자유 발화 원문은 `attempts.answer_meta`, `cafe_visit_stages.payload` 등 일반 학습 테이블에 저장하지 않습니다.
- 학습 DB에는 선택지 ID, 오개념 태그, 사다리 상태처럼 허용된 구조 데이터만 저장합니다.
- 원문 저장은 Mormi-AI가 학습자의 동의와 보존 정책에 따라 처리합니다.
- 토큰은 SHA-256 해시, 비밀번호는 BCrypt 해시로만 보관합니다.
- 학생·교사·내부 서비스 API는 각각 Bearer 역할과 서비스 키로 분리합니다.

## 기술 스택

| 구분 | 기술 |
| --- | --- |
| Language | Java 21 |
| Framework | Spring Boot 4.0.7, Spring MVC, Spring Security, Spring Data JPA |
| Database | PostgreSQL 16, Flyway |
| API | REST, Bean Validation, springdoc-openapi |
| Test | JUnit Jupiter, Spring Boot Test, Testcontainers |
| Build | Gradle Wrapper |
| Delivery | Docker, GitHub Actions, NCP Container Registry, NCP Web/WAS VM |

## 빠른 시작

### 1. 요구 사항

- JDK 21
- Docker 또는 PostgreSQL 16

### 2. 저장소와 로컬 DB 준비

```bash
git clone https://github.com/flyai-y2s2/Mormi-BE.git
cd Mormi-BE

docker run --name mormi-postgres \
  -e POSTGRES_DB=mormi \
  -e POSTGRES_USER=mormi \
  -e POSTGRES_PASSWORD=mormi \
  -p 5432:5432 \
  -d postgres:16-alpine
```

### 3. 애플리케이션 실행

기본 프로필은 `local`입니다. Flyway가 시작 시 스키마를 자동으로 구성합니다.

```bash
DB_USERNAME=mormi \
DB_PASSWORD=mormi \
./gradlew bootRun
```

```bash
curl http://localhost:8080/health
```

로컬에서는 다음 주소에서 API 명세를 확인할 수 있습니다.

- Swagger UI: <http://localhost:8080/swagger-ui/index.html>
- OpenAPI JSON: <http://localhost:8080/v3/api-docs>

AI 대화 기능까지 실행하려면 `MORMI_DIALOGUE_BASE_URL`과 `MORMI_DIALOGUE_SERVICE_KEY`를 함께 설정해야 합니다. 두 값 없이도 서버는 실행되지만 AI 기반 대화 기능은 사용할 수 없습니다.

## 환경 변수

| 변수 | 필수 조건 | 기본값 / 설명 |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | 배포 시 | 로컬 기본값 `local`, 배포 `dev`, 테스트 `test` |
| `DB_HOST` | `dev` | PostgreSQL 호스트 |
| `DB_PORT` | `dev` | `5432` |
| `DB_NAME` | `dev` | PostgreSQL 데이터베이스명 |
| `DB_USERNAME` | `local`, `dev` | PostgreSQL 사용자명 |
| `DB_PASSWORD` | `local`, `dev` | PostgreSQL 비밀번호 |
| `CORS_ALLOWED_ORIGINS` | 선택 | 허용 FE 오리진. 기본 `http://localhost:3000` |
| `MORMI_DIALOGUE_BASE_URL` | AI 연동 시 | Mormi-AI FastAPI 주소 |
| `MORMI_DIALOGUE_SERVICE_KEY` | AI 연동 시 | AI의 `MORMI_SERVICE_API_KEY`와 같은 서버 전용 키 |
| `MORMI_DIALOGUE_READ_TIMEOUT_SECONDS` | 선택 | AI 응답 제한 시간. 기본 `45`초 |
| `MORMI_OBSERVATION_INGEST_KEY` | 관찰 수집 시 | AI → BE `/internal/**` 호출용 서비스 키 |
| `MORMI_LOCAL_REPORT_ADMIN_ENABLED` | 관리자 리포트 사용 시 | 기본 `false` |
| `MORMI_LOCAL_REPORT_ADMIN_KEY` | 관리자 리포트 사용 시 | Next.js 서버와 공유하는 전용 키 |

> 서비스 키와 DB 비밀번호는 프런트엔드 공개 환경 변수, Git 저장소, Docker 이미지에 포함하지 않습니다.

## API 한눈에 보기

모든 학습 API는 `Authorization: Bearer <access_token>` 인증이 필요합니다.

| Prefix | 역할 |
| --- | --- |
| `/v1/auth` | 학생·교사 가입, 로그인, 로그아웃 |
| `/v1/learners` | 학습자 프로필, 동의, 캐릭터 이름, 별노트 |
| `/v1/cohorts` | 교사 전용 학급·참여 번호·학급 리포트 |
| `/v1/learning-sessions` | 집 학습 세션, 문제 시도, 가르치기, 정산 |
| `/v1/cafe-visits` | 카페 방문과 단계별 학습 |
| `/v1/amusement-park-visits` | 놀이동산 방문과 해금 학습 |
| `/v1/dialogue` | AI 대화 조회와 응답 |
| `/v1/progress`, `/v1/themes` | 전체 진행도와 장소 해금 상태 |
| `/v1/reports` | 개인 학습 리포트와 발화 근거 |
| `/internal/v1/observations` | AI 서비스 전용 관찰 이벤트 수신 |
| `/health`, `/actuator/health` | 상태 확인 |

요청·응답 예시와 구현 상태는 [API 목록](docs/API_LIST.md), 클라이언트가 처리할 오류는 [오류 코드 표](docs/ERROR_CODES.md)에서 확인할 수 있습니다.

## 프로젝트 구조

```text
Mormi-BE/
├── src/main/java/com/mormi/backend/
│   ├── auth/              # 계정, 토큰, 역할 인증
│   ├── learner/           # 학습자와 동의 정책
│   ├── session/           # 집 학습 세션과 문제 시도
│   ├── cafe/              # 카페 학습 흐름
│   ├── amusementpark/     # 놀이동산 학습 흐름
│   ├── dialogue/          # Mormi-AI 연동과 대화 소유권
│   ├── progress/          # 진행도와 테마 해금
│   ├── reward/            # 보상 원장
│   ├── organization/      # 기관, 교사, 학급
│   ├── observation/       # AI 관찰 이벤트 수집
│   ├── report/            # 개인·학급 리포트
│   └── starnote/          # 별노트 수집과 조회
├── src/main/resources/
│   ├── db/migration/      # Flyway 마이그레이션
│   └── application-*.yml  # 환경별 설정
├── src/test/              # 단위·통합·계약 테스트
├── docs/                  # API, ERD, 오류, 배포 문서
├── deploy/                # NCP 배포 요청·롤백 스크립트
└── scripts/               # 개발 데이터 초기화와 smoke test
```

## 테스트

```bash
./gradlew test
```

통합 테스트는 Testcontainers로 PostgreSQL 16 컨테이너를 실행합니다. 로컬 Docker가 실행 중이어야 하며 별도 테스트 DB 환경 변수는 필요하지 않습니다.

클린 상태에서 전체 빌드와 테스트를 수행하려면 다음 명령을 사용합니다.

```bash
./gradlew clean build
```

## 배포

```text
develop push
  → GitHub Actions 빌드·테스트
  → Docker 이미지 빌드
  → NCP Container Registry push
  → Private Web/WAS VM 배포 에이전트
  → 헬스체크 후 컨테이너 교체 또는 자동 롤백
```

`develop` 대상 Pull Request는 빌드와 테스트를 실행합니다. 자동 배포는 `develop`에 푸시될 때 시작되며, GitHub Actions에서 수동 실행도 가능합니다. 환경 변수, 네트워크, 롤백 절차는 [배포 가이드](docs/DEPLOYMENT.md)를 참고하세요.

## 관련 저장소

| 저장소 | 역할 |
| --- | --- |
| [Mormi-FE](https://github.com/flyai-y2s2/Mormi-FE) | Next.js 화면과 BFF |
| [Mormi-AI](https://github.com/flyai-y2s2/Mormi-AI) | FastAPI 기반 AI 대화, 도움 카드, 별노트 생성 |
| [Mormi-INFRA](https://github.com/flyai-y2s2/Mormi-INFRA) | NCP 네트워크, VM, DB, 배포 인프라 |
