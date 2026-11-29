# Deployment

`develop` push → GitHub Actions가 빌드·테스트 → Docker 이미지를 NCP Container Registry(NCR)에 push → 배포 버킷에 배포 요청 작성 → NCP Web/WAS VM의 배포 에이전트가 요청을 가져가 컨테이너 교체 → 결과를 Actions에 표시.

```
GitHub Actions (develop push)
  ├─ ./gradlew build (Testcontainers PostgreSQL)
  ├─ docker build → NCR push           (mormi-registry.kr.ncr.ntruss.com/mormi-backend:<sha>)
  ├─ deploy/request-ncp-deploy.sh      → 배포 버킷 deploy/backend.json
  └─ 결과 대기                           ← 배포 버킷 deploy/backend.status.json

NCP Web/WAS VM (Private 서브넷)
  └─ mormi-deploy-agent (1분마다)
       ├─ secrets/backend.env → /etc/mormi-backend/mormi.env
       ├─ docker pull <sha>
       └─ 이미지 안의 /deploy/ncp-deploy.sh 실행
            ├─ mormi-backend 교체 (mormi-services 네트워크, 호스트 포트 없음)
            ├─ /health 확인. 실패하면 이전 이미지로 되돌림
            └─ BE 위치에서 AI /health, 서비스 키 인증 확인
```

VM은 Private 서브넷에 있어 SSH로 들어가지 않는다. 에이전트, 버킷, VM 구성은 [Mormi-INFRA `deploy/`](https://github.com/flyai-y2s2/Mormi-INFRA/tree/main/deploy)가 관리한다. PR은 빌드·테스트만 하고 배포하지 않는다.

---

## 1. GitHub에 등록할 값

### Secrets

| 이름 | 값 |
| --- | --- |
| `NCP_CI_ACCESS_KEY` | CI 전용 Sub Account Access Key. NCR push와 배포 버킷 `deploy/*` 읽기·쓰기 권한만 준다 |
| `NCP_CI_SECRET_KEY` | 위 키의 Secret Key |

### Variables (선택)

| 이름 | 기본값 |
| --- | --- |
| `NCR_REGISTRY` | `mormi-registry.kr.ncr.ntruss.com` |
| `DEPLOY_BUCKET` | `mormi-pilot-deploy` |

예전 AWS 값(`AWS_DEPLOY_ROLE_ARN`, `EC2_SSH_KEY`, `EC2_HOST`, `EC2_USER`, `MORMI_OBSERVATION_INGEST_KEY`, `AWS_REGION`, `ECR_REPOSITORY`)은 더 이상 쓰지 않는다.

---

## 2. 환경변수 파일

NCP 콘솔 → Object Storage → `mormi-pilot-deploy` 버킷의 `secrets/backend.env`에 올린다. 에이전트가 배포할 때마다 받아 VM의 `/etc/mormi-backend/mormi.env`(root 전용, 600)에 쓴다. GitHub과 이미지에는 넣지 않는다.

```dotenv
SPRING_PROFILES_ACTIVE=dev
DB_HOST=<Terraform 출력 db_private_domain>
DB_PORT=5432
DB_NAME=mormi_be
DB_USERNAME=mormi_be
DB_PASSWORD=<Terraform random_password.db["be"]>
MORMI_DIALOGUE_BASE_URL=http://<AI VM 사설 IP>:8000
MORMI_DIALOGUE_SERVICE_KEY=<AI의 MORMI_SERVICE_API_KEY와 같은 값>
MORMI_DIALOGUE_READ_TIMEOUT_SECONDS=45
# AI -> BE 관찰 이벤트 수신 키. AI 전송기 설정과 같은 값. 생성: openssl rand -hex 32
MORMI_OBSERVATION_INGEST_KEY=<AI 전송기와 같은 값>
# Next.js 교사용 리포트 프록시만 쓰는 서버 간 키. 생성: openssl rand -hex 32
MORMI_LOCAL_REPORT_ADMIN_ENABLED=true
MORMI_LOCAL_REPORT_ADMIN_KEY=<mormi-web LOCAL_REPORT_ADMIN_KEY와 같은 값>
```

배포 스크립트는 `MORMI_DIALOGUE_BASE_URL`, `MORMI_DIALOGUE_SERVICE_KEY`, `MORMI_OBSERVATION_INGEST_KEY` 중 하나라도 비어 있으면 실행 중인 컨테이너를 건드리지 않고 실패한다. 값을 바꾼 뒤에는 새 배포 요청을 보내야 반영된다.

`MORMI_OBSERVATION_INGEST_KEY`가 없으면 `/internal/**`이 전부 401이 된다. 설정 누락이 인증 해제가 되면 안 되므로, 빠뜨리면 잠기는 쪽이 기본값이다.

교사용 학습자 검색은 `MORMI_LOCAL_REPORT_ADMIN_ENABLED=true`와 `MORMI_LOCAL_REPORT_ADMIN_KEY`가 모두 있을 때만 열린다. 같은 키를 `mormi-web`의 서버 전용 `LOCAL_REPORT_ADMIN_KEY`에 넣고, 브라우저에는 노출하지 않는다. 교사용 비밀번호 원문은 `mormi-web`에만 둔다. `mormi-web`은 접속자 IP를 HMAC으로 익명화한 식별값과 성공 여부만 백엔드에 보내며, 백엔드는 식별값별 5회 실패 시 10분 동안 추가 로그인을 차단한다. 백엔드를 여러 인스턴스로 늘릴 때는 이 상태를 Redis 같은 공유 저장소로 옮긴다.

---

## 3. 네트워크

`mormi-backend`는 호스트 포트를 열지 않는다. 같은 VM의 `mormi-web`(Next.js)이 `mormi-services` 네트워크에서 `http://mormi-backend:8080`으로 호출한다. 외부 요청은 ALB → Nginx(80) → Next.js 순서로 들어온다.

---

## 4. 배포와 확인

- `develop`에 push하거나 Actions → `CI/CD (PR 검증, develop → NCR → NCP)` → `Run workflow`
- `Request deploy and wait for the VM` 단계가 VM 결과와 배포 로그 마지막 40줄을 보여 준다.
- 에이전트는 1분마다 요청을 확인하고, 배포 스크립트는 최대 40분까지 돈다. Actions는 최대 45분 기다린다.

VM에서 직접 확인해야 할 때는 Bastion을 켜고 접속한다(Mormi-INFRA README의 Bastion 절).

| 상황 | 명령 |
| --- | --- |
| 컨테이너 상태 | `docker ps -a --filter name=mormi-backend` |
| 실시간 로그 | `docker logs -f mormi-backend` |
| 현재 이미지 | `docker inspect --format '{{.Config.Image}}' mormi-backend` |
| 에이전트 기록 | `journalctl -u mormi-deploy-agent` |
| 배포 전체 로그 | `/var/log/mormi-deploy/backend-<request_id>.log` |

---

## 5. Rollback

- 배포 중 새 컨테이너가 `/health`에 응답하지 않으면 스크립트가 직전 이미지로 자동으로 되돌린다.
- 그 밖에 이전 버전으로 돌리려면 Actions에서 이전에 성공한 `develop` 실행을 **Re-run all jobs** 한다. 그 커밋을 다시 빌드해 새 요청으로 배포한다.
- 이미지는 NCR에 `mormi-backend:<sha>`로 남는다. VM은 배포에 성공하면 쓰지 않는 이미지를 지운다.

---

## 6. 테스트가 DB 없이 동작하는 이유

- `BackendApplicationTests`는 `@Testcontainers` + `@ServiceConnection` + `postgres:16-alpine`을 사용한다. Spring Boot가 Testcontainer의 datasource를 자동으로 주입하므로 `DB_HOST` 등 env 변수 없이도 컨텍스트가 로드된다.
- `build.gradle`의 `test` 태스크에서 `SPRING_PROFILES_ACTIVE=test`를 강제하므로 `application-test.yml`이 로드되고 `application-dev.yml`은 로드되지 않는다.
- Flyway 마이그레이션은 Testcontainer Postgres에 그대로 적용되고, `ddl-auto=validate`가 스키마 정합성까지 검증한다.

---

## 7. 관련 파일

- `Dockerfile`: 런타임 이미지 (Java 21 JRE Alpine, non-root). `/deploy/ncp-deploy.sh` 포함
- `.dockerignore`: `build/libs/app.jar`와 `deploy/ncp-deploy.sh`만 build context에 포함
- `deploy/ncp-deploy.sh`: VM에서 에이전트가 실행하는 배포 절차
- `deploy/request-ncp-deploy.sh`: Actions가 배포 요청을 쓰고 결과를 기다리는 스크립트
- `.github/workflows/deploy.yml`: CI/CD 워크플로
- `build.gradle`: `bootJar { archiveFileName = 'app.jar' }`로 산출물 경로 고정
