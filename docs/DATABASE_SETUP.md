# 데이터 파트: MySQL 실행·스키마 적용·검증

2026-12-06 · MySQL 8.4.8 · 전체 실행은 [공통 가이드](LOCAL_DEVELOPMENT.md) 기준

## DB 실행 방식

| 방식 | 저장·공유 |
|---|---|
| 기본 H2 | 백엔드 메모리. 재시작 시 데이터 삭제 |
| 프로젝트 Docker MySQL | 각 PC의 Docker 볼륨에 유지. 별도 공용 DB는 구성하지 않음 |
| 직접 설치한 MySQL | 본인 PC/준비한 서버의 스키마·전용 계정·TLS 설정을 별도로 준비 |

팀원마다 localhost는 자기 PC입니다. 다른 사람 계정·게시글이 자동으로 보이지 않습니다. 코드 공유와 DB 데이터 공유는 다릅니다. 추천 합성 JSON·입력 도구는 각자 같은 테스트 사례를 구성하는 자료입니다.

## Docker 도우미 — 권장

Docker Desktop을 켜고 저장소 루트에서:

```bash
python3 backend/scripts/local_mysql.py setup
python3 backend/scripts/local_mysql.py status
python3 backend/scripts/local_mysql.py run-backend --auth-mode local
```

Windows는 `python3`를 `py -3`로 바꿉니다. 기본 DB 3306/백엔드 8080이며 최초 다른 포트 설정은 `setup --db-port 3307 --backend-port 18081`입니다. 기존 파일이 있으면 setup은 설정을 유지합니다. 현재 수환님 PC는 DB 3307, 실제 SMTP 서버는 `run-backend --auth-mode smtp --run-port 18081`입니다.

도우미는 전용 계정·무작위 비밀번호·TLS 필수 연결·스키마 validate를 구성합니다. 개인 파일은 `~/.config/capstone-team-builder/` 아래에 있습니다. 경로 변경은 `CAPSTONE_LOCAL_CONFIG_DIR`로 지정합니다. 실제 파일 값은 공유하지 않습니다.

- `mysql-container.env`: 컨테이너 초기 계정·비밀번호
- `backend-mysql.env`: DB 연결·서버 포트·프로필·선택적 AI 설정
- 볼륨 `capstone-study-mysql-data`: MySQL 데이터

일반 `mvn spring-boot:run`은 개인 파일을 자동으로 읽지 않습니다. Docker 도우미로 설정한 환경은 `run-backend`로 실행합니다.

## 마이그레이션 파일과 적용 순서

| 파일 | 용도 |
|---|---|
| `000-baseline.sql` | users·profile·posts·study·chat 등 기본 구조. 새 빈 DB 전용 |
| `001-learning-diagnosis.sql` | 승인/문항 버전·회차·출제·답안 등 진단 저장 |
| `002-ai-diagnosis-integration.sql` | 채점 시도·단계 결과·사용자 BKT 관측 저장 |
| `003-local-schema-history.sql` | Docker 도우미의 적용 이력·파일 해시 |
| `004-live-assessment-selection-seed.sql` | 실제 진단의 selection_seed |
| `005-school-email-auth.sql` | 이메일 인증 필드·email_verifications |

도우미의 새 볼륨은 000→001→002→003→004→005 순서로 구성됩니다. 기존 볼륨은 이력과 컬럼을 검사하여 필요한 004·005를 적용합니다. 2026-12-05 AI 최종 병합으로 별도 업무 테이블 마이그레이션을 추가하지 않았습니다.

기존 DB는 먼저 백업하고 관련 백엔드를 종료한 뒤:

```bash
python3 backend/scripts/local_mysql.py migrate
```

이미 적용한 파일은 수정·재실행하지 않습니다. 해시 불일치·일부 컬럼만 적용된 상태는 기존 DB를 지우지 말고 담당자와 확인합니다. 000을 기존 DB에 다시 적용하지 않습니다. 도우미의 migrate는 기본 000~002와 로컬 이력이 준비된 DB를 전제로 하며 임의 외부 DB를 자동 채택하지 않습니다.

## 직접 설치한 MySQL

도우미 대신 직접 구성하는 경우 다음을 준비합니다.

1. MySQL 8.4.8과 TLS 연결, `capstone_study_db` 스키마
2. 해당 스키마만 사용할 앱 전용 계정 (예: `capstone_study_app`), 개인 비밀번호
3. 새 빈 DB에 000→001→002→004→005를 순서대로 한 번 적용. 기존 DB는 실제 적용 상태를 먼저 확인하고 누락된 변경만 적용
4. 백엔드에서 `mysql,local` 또는 `mysql,smtp` 프로필과 `validate`로 실행

Workbench에서는 대상 DB를 명확히 선택하고 저장소의 `backend/db/mysql/` 파일을 순서대로 엽니다. 003은 도우미 관리 이력이므로 수동 구성에서는 필수가 아닙니다. 이후 도우미가 기존 외부 DB를 자동 관리한다고 가정하지 않습니다.

Mac zsh, 저장소 루트에서:

```zsh
export CAPSTONE_DB_HOST='127.0.0.1'
export CAPSTONE_DB_PORT='3306'
export CAPSTONE_DB_NAME='capstone_study_db'
read -r 'CAPSTONE_DB_USER?MySQL 앱 계정: '
```

```zsh
read -r -s 'CAPSTONE_DB_PASSWORD?MySQL 앱 계정 비밀번호: '; echo
```

```zsh
export CAPSTONE_DB_USER CAPSTONE_DB_PASSWORD
export SPRING_PROFILES_ACTIVE='mysql,local'
export SPRING_JPA_HIBERNATE_DDL_AUTO='validate'
cd backend
mvn spring-boot:run
```

Bash 입력은 `read -r -p 'MySQL 앱 계정: ' CAPSTONE_DB_USER`, 비밀번호는 `read -r -s -p 'MySQL 비밀번호: ' CAPSTONE_DB_PASSWORD; echo`입니다.

Windows PowerShell, 루트에서:

```powershell
$env:CAPSTONE_DB_HOST = '127.0.0.1'
$env:CAPSTONE_DB_PORT = '3306'
$env:CAPSTONE_DB_NAME = 'capstone_study_db'
$env:CAPSTONE_DB_USER = Read-Host 'MySQL 앱 계정'
$dbSecret = Read-Host 'MySQL 앱 계정 비밀번호' -AsSecureString
$env:CAPSTONE_DB_PASSWORD = [System.Net.NetworkCredential]::new('', $dbSecret).Password
$env:SPRING_PROFILES_ACTIVE = 'mysql,local'
$env:SPRING_JPA_HIBERNATE_DDL_AUTO = 'validate'
cd backend
mvn spring-boot:run
```

smtp를 선택하려면 같은 터미널에 [메일 설정](SCHOOL_EMAIL_AUTH_INTEGRATION.md)을 추가하고 프로필을 `mysql,smtp`로 바꿉니다. 직접 실행할 때는 도우미의 개인 파일을 읽지 않으므로 승인 키·AI 설정도 프로세스 환경변수에 준비해야 합니다.

mysql 프로필 자체의 ddl-auto 기본값은 update입니다. 준비된 스키마를 확인하는 위 절차에서는 validate를 명시합니다. 앱이 실행됐다는 이유만으로 기존 데이터 보존·실제 API 저장까지 모두 검증됐다고 기록하지 않습니다.

## 저장 확인과 데이터 보존

학교 인증 계정으로 가입 → 프로필 수정 → 미래 일정 스터디 작성 → 다른 계정 신청 → 개설자 수락을 실행합니다. 서버 종료·재시작 후 재로그인하고 기존 글·신청 상태가 유지되는지 확인합니다. 진단은 본인 회차·답안·채점 시도·단계 결과·관측을 조회합니다. API 응답에는 정답·채점 기준·다른 사용자의 회차를 노출하지 않습니다.

005는 기존 계정을 자동 인증하지 않습니다. 학교 이메일 소유 확인 후 사용하며 일반 이메일·합성 계정의 계정 이전은 별도 협의합니다.

루트의 `ai-recommendation-v1-stage-correction.sql`, `ai-recommendation-v1-stage-pl.sql`은 `capstone_recommendation_test` 스키마를 명시한 **합성 추천 테스트 자료**입니다. 일반 실행용 마이그레이션으로 적용하지 않습니다. [추천 데이터 안내](AI_RECOMMENDATION_TEST_DATA.md)를 참고하세요. 공개 합성 계정은 학교 인증 정책으로 실제 로그인할 수 없습니다.

## 백업·종료

Workbench의 Data Export 또는 팀에서 검증한 MySQL 백업 절차로 적용 전 백업을 남깁니다. Docker 데이터와 개인 접속 설정 파일을 함께 보관합니다. DB 덤프는 실제 계정·답안 정보가 있으므로 Git에 올리지 않습니다.

```bash
python3 backend/scripts/local_mysql.py stop
```

위 명령은 DB 컨테이너를 중지하고 볼륨을 유지합니다. 프론트·백엔드도 각각 Ctrl+C로 종료합니다. 볼륨 삭제·docker compose down -v를 종료 절차로 사용하지 않습니다.

## 테스트 DB는 실사용 DB와 분리

백엔드 테스트는 일부 데이터를 커밋하므로 자신의 계정·글이 있는 DB에 `mvn test`를 실행하지 않습니다. 관리자가 매번 새 검증 스키마·전용 계정을 만들고 000→001→002→004→005를 준비합니다. 승인 키는 현재 문항 원장과 일치하는 값을 테스트 터미널에 전달합니다.

수동 MySQL 환경변수를 **새 검증 DB 값**으로 설정한 다음 다음을 추가합니다. Mac/Linux:

```bash
export SPRING_PROFILES_ACTIVE=mysql
export SPRING_PROFILES_INCLUDE=mysql
export SPRING_JPA_HIBERNATE_DDL_AUTO=validate
```

PowerShell:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'mysql'
$env:SPRING_PROFILES_INCLUDE = 'mysql'
$env:SPRING_JPA_HIBERNATE_DDL_AUTO = 'validate'
```

backend 폴더에서 `mvn test`를 실행합니다. INCLUDE는 prod 보안 테스트의 프로필 전환에도 MySQL 설정을 포함하기 위한 것입니다. 실제 SMTP·OpenAI API 호출은 모의 처리합니다. 테스트가 끝나면 검증용으로 만든 DB와 계정만 관리자의 승인된 정리 절차로 정리합니다.

2026-12-05 통합 코드에서 H2와 새 MySQL 검증 스키마의 백엔드 테스트가 각각 61개 통과했습니다. 상세 데이터 구조는 [진단 저장](LEARNING_PERSISTENCE.md), [AI 채점/BKT 저장](AI_DIAGNOSIS_PERSISTENCE.md)을 참고하세요.
