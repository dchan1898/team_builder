# AI 기능 팀 main 통합 — 합의 결정 및 구현 경계 (2026-11-23)

## 적용 대상
- GitHub: `knut-capstone/team_builder`, `main` + `juhyeong-AI` 작업 결과.
- 원본 개발 디렉터리명 `AI_Project`는 로컬 작업 폴더이고, 최종 저장소 루트는 `team_builder/`.
- 통합 명세: `AI/specs/integration-contract.json` (v1.0.0).
- 승인 원본: `AI/data/approved/*.json` 200개와 `AI/data/approvals/ledger.json`; 서명 키는 Git에 포함하지 않는다.
- 추가로 원격 AI 브랜치에 반영된 수준·멘토·주제 **3종 추천** 및 역할 지정 코드를 함께 보존한다.

## 사용자가 선택한 6가지 기준

| 선택 | 결정 | 실제 반영 및 제약 |
|---|---|---|
| 2-1 B | **단계별 BKT** | `bkt-params.json`의 PER_STAGE 유지. 프론트 API 계약을 `stages[].observedPosterior/nextQuestionPrior` 중심으로 변경. `UserStageState`에 두 확률 분리 저장. |
| 2-2 B | **AI의 10개 개념 ID** | `AI/specs/concepts.json`이 식별자 원본. 프론트 결과의 기존 5개 표시 ID는 정식 확률 단위로 사용하지 않음. 문항 `conceptId`는 10개 체계 유지. |
| 2-3 A | **서명된 승인 JSON 정본** | 200개 승인 문항과 HMAC 원장은 그대로 보존. DB는 평가 회차·응답·인덱스·관측 이력 등 파생 데이터만 소유하며, 승인 JSON을 독립 수정하지 않음. |
| 2-4 A | **난이도 정책 유지, 부족 문항 추가** | `assessment-policies.json`의 승급/고급 quota 수정 없음. `AI/data/grading/difficulty-coverage.json`에 상위 난이도 문항 부족량을 기록. 실제 신규 문제/승인은 원본·검수 자료가 없어 **미완료**. |
| 2-5 B | **NEEDS_REVIEW는 미확정** | 서술형 채점의 `bktCorrect=null`; BKT 관측·P(L) 변화 횟수는 갱신하지 않음. 다음 문제 진행·재시도 정책은 평가 API 연동 단계에서 결정 필요. |
| 2-6 B | **운영 API 보호 정책** | Spring `prod` 프로필에 API 세션 접근 제어·CSRF 쿠키/헤더 검증 추가. 프론트 공통 API 클라이언트에 토큰 전달 경로 추가. 개발 프로필은 기존 테스트 동작 유지. 실제 배포/운영 보안 시험은 별도. |

## 함께 유지하는 JSON 명세
1. **평가 시점과 평가 종류**: `timing=PRE|POST` 및 `assessmentMode=LEVEL|PROMOTION`을 서로 다른 속성으로 유지. 모든 조합의 허용 여부는 미정.
2. **진단 결과**: `diagnosisId`, `parameterVersion`, `stageId`, `stages[].observedPosterior/nextQuestionPrior/evidenceCount/status/reasonCodes`. 개념별 정오답은 별도의 `conceptEvidence[]`; 개념별 P(L) 생성 금지.
3. **문항 내부 원본과 학생용 응답**: 내부 `question.schema.json`의 RIGHT/ANSWER_RULE/APPROVED_CODE는 프론트로 노출하지 않음. 승인 문항을 학생용 DTO로 가공하는 실제 문항 조회 API는 아직 미구현.
4. **판정 상태**: 회차 `IN_PROGRESS|COMPLETED`와 답안 `CORRECT|INCORRECT|NEEDS_REVIEW`를 구분.
5. **추천**: `level/mentor/topic` 3개 모드 독립 유지. `AI/specs/recommendation-policy.json`의 최빈 단계·P(L) 격차·최고 P(L)·변화 횟수 규칙 유지. `topicId=1`은 더 이상 프론트 계약에 고정하지 않음.

## 기존 팀 구조와 통합 후 경로

```text
team_builder/
├─ README.md
├─ frontend/src/
│  ├─ api/learningApi.ts              # 진단 timing/mode 및 단계별 결과 계약
│  ├─ api/apiClient.ts                # 세션·운영 CSRF 토큰 전송
│  ├─ pages/DiagnosisResultPage.tsx   # 단계별 P(L) 결과
│  ├─ pages/LearningHistoryPage.tsx   # PRE/POST + LEVEL/PROMOTION
│  └─ components/RecommendationPanel.tsx  # 기존 3종 추천 유지
├─ backend/
│  ├─ pom.xml                         # AI/java의 소스 재사용
│  └─ src/main/java/com/capstone/backend/
│     ├─ config/ProductionSecurityConfig.java
│     ├─ config/ProductionCsrfController.java
│     ├─ grading/                      # 서술형 6단계 채점·승인 확인
│     ├─ learning/                     # 단계별 관측값·추천 상태
│     └─ recommendation/               # 수준·멘토·주제 추천
├─ AI/
│  ├─ specs/{concepts,bkt-params,assessment-policies,question.schema,recommendation-policy,integration-contract}.json
│  ├─ data/{drafts,approved,approvals,grading}/
│  ├─ java/src/main/java/com/capstone/ai/{assessment,bkt,recommendation}/
│  └─ python/{validators,converters,tests}/
└─ docs/
   ├─ AI_GRADING_INTEGRATION.md
   ├─ AI_RECOMMENDATION_SPEC_2026-11-23.md
   └─ AI_MAIN_INTEGRATION_2026-11-23.md
```

## 운영 보안 활성화 조건
- `SPRING_PROFILES_ACTIVE=prod`: 서버의 `ProductionSecurityConfig` 활성화. `SessionUsers.LOGIN_USER_ID`를 가진 로그인 세션을 `/api/**`에서 요구하고, `signup/login/csrf`는 공개.
- `GET /api/auth/csrf`: 세션 기반 상태 변경 요청에 사용할 토큰 발급.
- `VITE_PRODUCTION_CSRF=true`: 프론트 공통 클라이언트가 POST/PUT/PATCH/DELETE 전 서버 CSRF 토큰을 받아 `X-XSRF-TOKEN` 헤더로 전달.
- 프론트·백엔드가 다른 출처인 경우 운영 서버 `security.allowed-origin`을 신뢰 가능한 출처 하나로 지정. 같은 출처 배포라면 CORS 추가 허용은 불필요.
- 운영 전 TLS, 세션 쿠키 SameSite·Secure·HttpOnly, 배포 비밀 환경변수, 인증 실패·타인 정보 접근 차단을 추가로 점검해야 함.
- `OPENAI_API_KEY`, `AI_APPROVAL_HMAC_KEY`는 **서버에만** 구성하고 클라이언트·Git·로그에 포함하지 않는다.
- `AI_GRADING_ENABLED`는 기본 `false` 유지. 시험키·서비스 환경을 확정하지 않은 상태에서 유료 AI 실호출을 활성화하지 않음.

## 난이도 충족 차단 조건 (2-4 A)
승인 문항 200개 현황: BASIC 40개 EASY, BEGINNER 60개 EASY, INTERMEDIATE 60개 EASY, ADVANCED 40개 MEDIUM.
고정 난이도 quota의 **한 회차 최소 조건**을 충족하려면 추가 승인 문항이 최소 **23개** 필요:
- BASIC MEDIUM 2개
- BEGINNER MEDIUM 3개, HARD 2개
- INTERMEDIATE MEDIUM 5개, HARD 4개, VERY_HARD 1개
- ADVANCED HARD 4개, VERY_HARD 2개

위 수치는 **하한**이며, 개념 배정·재응시·중복 방지까지 충족하는 실제 필요량은 더 많을 수 있다. 문항을 임의 생성·재승인하지 않으며 해당 난이도 문항이 없는 평가 실행은 불가능하다고 명시한다.

## 미완료(결합만으로 자동 완성되지 않음)
- `/api/diagnoses` 시작·출제·제출·종료, 문항 ID 선택·중복 방지 및 시험 회차 DB 저장은 미구현.
- 서술형 `NEEDS_REVIEW` 이후 재시도·보류 회차 처리 정책과 BKT 확정 업데이트 자동 호출 경로는 미구현.
- 승인 JSON→DB 색인 동기화 방식, 다중 서버 서명 검증 키 배포 및 백업은 미확정.
- 실제 외부 AI 호출·프로덕션 서버 배포 시험은 별도 검증 필요.
- 이번 병합은 **명세 통합 및 현재 구현 코드 결합**이며, 미구현 서비스를 완료했다고 선언하지 않는다.

## 검증 근거
- Python: `AI/python/tests`의 명세·문항·승인 검증.
- Java AI: `AI/java` 평가·BKT·추천 계산기 단위시험.
- 프론트: `npm run check:learning`, `npm run build`, `npm run lint`.
- 백엔드: Spring 채점·추천·운영 보안 통합시험.
- Git: `juhyeong-AI` 정리 후 `main`을 명시적으로 선택한 사용자의 지시에 따라 병합. 다른 담당자의 개발 브랜치는 자동으로 병합하지 않는다.
