# AI 진단 저장 계층

2026-12-06 실행 안내 갱신 · 최신 DB 구성·환경변수·검증 방법은 [데이터 파트 안내](DATABASE_SETUP.md), 전체 실행은 [공통 가이드](LOCAL_DEVELOPMENT.md)를 기준으로 합니다.

기존 학습진단 회차, 답안, 개념 결과는 기존 Repository로 읽습니다. 신규 회차는 `DiagnosisAssessmentStore`를 사용합니다. `PRE + LEVEL`, `POST + LEVEL`, `PRE + PROMOTION`을 허용합니다. AI 정책상 최종 단계에는 승급 평가가 없습니다. 사후 회차는 같은 사용자의 완료된 사전 LEVEL에 연결됩니다.

신규 회차에는 평가 모드·단계·번호·정책 버전과 시작 시점의 단계 BKT 상태가 저장됩니다. 회차별 결과는 고정된 초기 상태와 순서대로 확정된 답안으로 복원합니다. 사용자 최신 상태에는 동시에 진행 중인 여러 회차의 확정 관측이 직렬로 누적됩니다. 현재 새 회차는 평가 정책 2.4.0·BKT 2.9.0을 사용합니다. 기존 지원 파라미터 버전 2.3.0~2.8.0 회차는 고정된 버전 계산으로 재현하고 신규 회차는 기존 누적 확률을 이어받습니다.

## 서비스 연결

1. 관리 경로에서 진단 개념을 등록하고 `DiagnosisQuestionBank.importApproved`로 JSON과 승인 원장을 검증해 가져옵니다. 문항 ID와 본문 해시가 버전 키입니다. `revoke`는 해당 버전만 신규 후보에서 제외하며 출제 당시 스냅샷은 보존합니다. 현재 승인 묶음에서 철회된 버전을 서비스가 알아차리도록 운영 배포 경로에서 철회 정보를 반영해야 합니다.
2. `DiagnosisItemStore.issue`로 순서대로 출제하고, 학생에게는 `studentQuestion`의 DTO만 반환합니다. 객관식에서는 출제 당시 보기 순서를 저장합니다. `pinnedGradingPayload`와 `GradeWork`는 서버 내부용입니다.
3. 회차 소유자의 제출을 `submit`으로 처리합니다. `beginGrade`를 별도 트랜잭션으로 완료한 다음 외부 호출을 실행합니다. 같은 시도 ID로 `recordGrade`를 호출해 결과를 저장합니다. 타임아웃은 해당 시도의 `NEEDS_REVIEW` 결과로 기록합니다. 작업자가 사라진 경우 RUNNING 시도를 만료 처리하는 작업은 API 연결 시 필요합니다.
4. 최초 채점과 최대 두 번의 재채점 동안 미확정 답안은 다음 출제와 BKT 반영을 막습니다. 세 번째 보류 후 `finish`는 단계 결과를 DEFERRED로 완료할 수 있습니다. 최종 정오답, 답안별 관측, 사용자 최신 단계 상태는 함께 커밋됩니다.

LiveAssessmentController/LiveAssessmentService에 본인 회차 권한, 실제 출제·제출·재채점·종료·이력·결과 API가 통합되었습니다. SignedQuestionCatalog가 승인 문항을 검증·색인합니다. 개인 환경의 키 설정과 실제 유료 채점·장애 복구 최종 검증은 별도로 수행합니다.

## 새 로컬 DB 자동 구성

빈 DB로 시작하는 팀원은 [로컬 실행 가이드](LOCAL_DEVELOPMENT.md)의 Docker 실행 도우미를 사용할 수 있습니다.
`000-baseline.sql`로 기본 테이블을 만든 뒤 001·002·실제 진단 004·학교 인증 005를 적용하며, 앱은 `validate`로 실행합니다. 003은 로컬 Docker의 적용 이력을 만듭니다.
기존 데이터가 있는 DB에는 000이나 이미 적용한 ALTER 스크립트를 재실행하지 않습니다.
2026년 12월 2일 MySQL 8.4.8 전용 검증 스키마에서 아래 3개 테스트 클래스의 8개 테스트가 통과했습니다. AI 채점 판정은 모의 값을 사용했습니다.

## 기존 DB의 MySQL 적용 순서

1. 검증용 스키마에 현재 main 기준 테이블을 준비합니다. 특히 `users`, `user_stage_states`, `learning_observations`가 필요합니다.
2. [001-learning-diagnosis.sql](../backend/db/mysql/001-learning-diagnosis.sql)을 적용합니다. 이미 적용된 스키마는 기존 매핑과 일치하는지 확인합니다.
3. 적용 전 기존 회차·답안·결과의 조회 기준을 기록하고 [002-ai-diagnosis-integration.sql](../backend/db/mysql/002-ai-diagnosis-integration.sql)을 한 번 적용합니다. MySQL DDL은 암묵적 커밋을 사용합니다. 002는 기존 데이터 백필 없이 컬럼·제약·테이블을 추가하고, 채점 보류를 위해 정오답의 NULL을 허용합니다.
4. 최신 진단 코드에 필요한 [004-live-assessment-selection-seed.sql](../backend/db/mysql/004-live-assessment-selection-seed.sql)을 한 번 적용합니다.
5. [005-school-email-auth.sql](../backend/db/mysql/005-school-email-auth.sql)로 학교 인증 스키마도 준비합니다. 기존 계정은 자동 인증하지 않습니다.
6. 검증 스키마용 DB 사용자·비밀번호와 AI 담당자에게 받은 `AI_APPROVAL_HMAC_KEY`를 환경변수로 설정하고 백엔드 폴더에서 다음을 실행합니다. `AiDiagnosisPersistenceTest`가 만드는 동시성 검증 데이터는 DB에 커밋되므로 매 실행마다 새 전용 검증 스키마를 사용합니다.

```powershell
$env:SPRING_PROFILES_ACTIVE = 'mysql'
$env:SPRING_JPA_HIBERNATE_DDL_AUTO = 'validate'
$env:CAPSTONE_DB_NAME = 'capstone_learning_ai_verify'
mvn '-Dtest=LearningPersistenceTest,AiDiagnosisPersistenceTest,ApprovedQuestionVerificationTest' test
```

## 실제 진단용 004 마이그레이션

`004-live-assessment-selection-seed.sql`은 출제 계획을 유지하는 `selection_seed BIGINT NULL`을 추가합니다.
기존 레코드를 삭제하거나 과거 출제 계획을 임의로 채워 넣지 않습니다.
로컬 Docker 환경은 DB 백업·백엔드 종료 후 `python3 backend/scripts/local_mysql.py migrate`로 적용합니다.
도우미는 적용 해시와 컬럼의 자료형·NULL 허용 상태를 확인하며, 이미 적용됐으면 ALTER를 반복하지 않습니다.
직접 구성한 MySQL에서는 004의 기존 적용 여부를 확인한 뒤 한 번만 적용합니다.

## 2026년 12월 3일 통합 검증

- H2와 새 MySQL 8.4.8 검증 스키마에서 백엔드 전체 테스트 48개가 각각 통과했습니다. 외부 AI 채점은 모의 처리했으며 유료 호출은 수행하지 않았습니다.
- MySQL 전체 테스트는 위의 `-Dtest` 옵션 없이 `mvn test`로 실행합니다. `SPRING_PROFILES_INCLUDE=mysql`도 설정해 `prod` 보안 테스트의 `@ActiveProfiles("prod")`에도 MySQL 설정이 포함되도록 합니다. `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`를 유지합니다.
- 일부 테스트가 데이터를 커밋하므로 같은 검증 스키마를 재사용하면 추천 결과에 이전 데이터가 포함될 수 있습니다. 새 스키마에 000·001·002·004·005를 적용하고 테스트하세요. 사용자 데이터를 보관하는 DB를 테스트 대상으로 사용하지 않습니다.
- 사용자 DB는 004 적용 전후 기존 20개 테이블의 행 수와 기존 컬럼 데이터 해시가 일치했습니다. 재실행 시 기존 로그인·프로필·모집글·참가 수락·채팅 데이터와 새 진단 목록·이력 API도 확인했습니다.

## 최신 통합 검증·현재 실행 상태

2026-12-05 `048d0bf` 최종 통합에서 H2/MySQL 백엔드 테스트가 각각 61개 통과했습니다. MySQL 검증 스키마·계정은 검증 후 정리했습니다. 기존 실사용 DB에는 이번 테스트를 실행하지 않았습니다. 2026-12-06 현재 유료 AI 호출은 HTTP 429·크레딧 잔액 0 확인 후 보류 중이며, 모의 판정 테스트를 실제 모델 성공으로 기록하지 않습니다. 학교 메일 수신·인증·로그인은 사용자 확인 완료입니다.
