# 캡스톤디자인 A조 — AI 학습진단 모듈

팀 저장소: https://github.com/knut-capstone/team_builder · AI 원본 작업 `juhyeong-AI`, 서비스 통합 `soohwan` (`048d0bf`)

## 통합 현황 (2026-12-06; 평가 정책 v2.4.0 · BKT v2.9.0 · 문항 스키마 v5.0.0)

사용자가 결정한 **기초 → 초급 → 중급 → 고급** 4단계 체계를 반영했습니다.
현재 버전은 명세·문항 검사·BKT 계산 모듈과 외부 AI 서술형 채점 인터페이스를 포함합니다. 객관식 100개·서술형 100개를 `APPROVED_CODE`로 등록했으며 각 문항의 서명된 승인 기록을 검증했습니다. Spring 백엔드의 실제 평가 회차·문항 출제·채점·단계별 BKT 저장·결과 및 이력 조회에 연결했습니다. 학교 이메일 인증 통합과 최종 검증 내용은 [통합 기록](../docs/AI_FINAL_INTEGRATION_2026-12-05.md)을 참고하세요.

| 구성 | 파일/모듈 |
| --- | --- |
| 개념·단계·선수관계 | `specs/concepts.json` |
| 수준/승급 평가 정책 | `specs/assessment-policies.json` |
| BKT 파라미터 및 분류 | `specs/bkt-params.json` |
| 신규 문항 스키마 | `specs/question.schema.json` |
| 통합 프론트·백엔드·AI JSON 계약 | `specs/integration-contract.json` (v1.0.0) |
| 출제 난이도 부족량 검증 | `data/grading/difficulty-coverage.json` |
| 원본 DRAFT 문제은행 200문항 | `data/drafts/` (객관식 001~010, 서술형 011~020) |
| 승인 문항 JSON 200개 | `data/approved/` (모두 `APPROVED_CODE`) |
| 출처·원본 행 대응표 | `data/grading/multiple_choice_sources.json`, `data/grading/short_answer_sources.json` |
| 문항 정적 검증 | `python/validators/validate_question.py` |
| 서술형 6단계 로컬 검사·검토 게이트 | `python/validators/answer_rules.py` |
| 서술형 Excel 채점 도메인 변환 | `python/converters/import_short_answer_excel.py` |
| 외부 AI 백엔드 채점 | `../backend/src/main/java/com/capstone/backend/grading/` |
| 인증코드 발급·검증 | `python/validators/approval_codes.py`, `python/validators/approve_question_bank.py` (발급·검증 200건) |
| 승인 기록 | `data/approvals/ledger.json` (서명 키는 저장소 밖에 보관) |
| 버전·개발 도구 | `specs/versions.json` |
| 확률 계산·상태 | `java/src/main/java/com/capstone/ai/bkt/` |
| 난이도·평가·승급·문항 슬롯 계획 | `java/src/main/java/com/capstone/ai/assessment/` |
| 정책 해석·유의사항 | `specs/DECISIONS.md` |

## 로컬 모의 모드의 실제 진단

- `VITE_USE_MOCK_API=true`여도 진단은 로컬 백엔드의 승인 JSON과 HMAC 검증을 사용합니다. 모의 로그인과 무관하게 브라우저별 로컬 진단 세션에서 평가하고, 일반 계정과 기록을 분리합니다.
- 기본 H2 메모리 개발 DB와 루프백 연결에서만 모의 진단 세션을 허용합니다. 운영 및 MySQL 프로필에서는 기존 서버 로그인이 필요합니다. 외부 AI 채점에는 기존 API 설정이 필요합니다.

## 규칙 요약

- 학습 범위를 4개 단계(기초, 초급, 중급, 고급), 10개 개념 그룹으로 관리합니다.
- 단계 순서와 **같은 단계 내부 나열 순서**가 선수관계입니다. 첫 3회 수준평가는 개념별 균등 배분·선행 개념 잔여 우선, 이후 및 승급평가는 균등 무작위 개념 배분입니다. 실제 문항 ID는 서명 검증된 승인 문항 풀에서 선택합니다.
- 난이도는 `EASY/MEDIUM/HARD/VERY_HARD`이며 단계별 출제 가능 범위가 다릅니다.
- 기초·초급·중급 LEVEL은 매 채점마다 **최근 연속 두 문항이 동일 난이도일 때** 정오답으로 상향·유지·하향을 결정합니다. 난이도 변경 직후 첫 문항은 상하향 판정 대상이 아니며, 범위를 초과하는 상향/하향은 유지입니다.
- 어려움(HARD)에서 매우 어려움(VERY_HARD) 진입은 실제 HARD 문항에서 4연속 정답일 때만 가능합니다. 2연속 정답에서 상향 준비, 오답 시 준비 취소입니다.
- 홀수 번째 및 마지막 문항도 직전 문항이 있으면 최근 두 문항의 학습 전이를 적용합니다. 기존 회차는 저장된 정책 버전 2.2.0 또는 2.3.0을 유지하고, 새 회차는 2.4.0을 사용합니다.
- BKT는 **개념별이 아니라 현재 단계별 P(L)** 를 기록하고, 가장 최근 관측 직후 P(L)을 추천에 사용합니다.
- P(L0)=0.300, P(S)=0.100, 기본 P(T)=0.000, 유형별 P(G)=3지 0.333 / 5지 0.200 / 서술형 0.100입니다. BKT 파라미터 버전 2.9.0은 새 평가부터 적용하며, 기존 회차는 저장된 2.3.0~2.8.0 계산을 보존합니다.
- 일반 LEVEL도 PROMOTION 및 ADVANCED LEVEL과 동일하게 현재 문항을 포함한 연속 정오답 문항 수에 따라 P(T)를 적용합니다. 정오답 반전 시 1회부터 다시 계산하며, 출제 난이도 판정 규칙은 유지합니다.
- PROMOTION과 ADVANCED의 LEVEL 평가는 **쉬움→보통→어려움→매우 어려움 순서(허용된 난이도만)**로 고정 문항을 배치하고, 난이도에 관계없이 최근 연속 두 문항에 학습 전이를 적용합니다.
- 모든 평가의 P(T)는 연속 정오답 1회이면 0이며, 2회 이상이면 현재 연속 구간의 실제 출제 난이도별 횟수를 집계합니다. 각 난이도의 2/3/4회 이상에 대한 정답·오답 계수는 bkt-params.json의 byDifficulty 표를 따릅니다. 혼합 난이도에서 난이도별 횟수가 1이면 해당 난이도의 2회 수치의 절반을 사용하며, 실제 횟수로 가중평균하여 추가 반올림 없이 적용합니다. 세 종류 이상의 난이도에도 동일한 공식을 적용합니다.
- 모든 평가에서 현재 문항을 포함한 연속 정오답 문항 수 1/2/3/4회 이상에 관측 반영 비율 a=0.100/0.117/0.133/0.150을 사용합니다. 난이도 변경과 무관하게 이어지며 정오답이 반전되면 1회로, 새 평가에서는 처음부터 산정합니다. 문항 관측 전 사전확률 L과 베이즈 계산 결과 B로 관측 확률 p=L+a(B-L)를 계산합니다. 명목 P(T)=t는 추가 배율 없이 적용하며, t>=0이면 다음 사전확률 p+(1-p)t, t<0이면 p+pt입니다. 반영 비율과 P(L)은 반올림하지 않습니다. 강제 상하한은 추가하지 않으며, 반대 부호의 전이 조건을 만족하면 0 또는 1에서 벗어날 수 있습니다.
- ADVANCED LEVEL은 10~15 중 총문항 수를 무작위로 정하고, 보통 2~4·어려움 4~8·매우 어려움 2~5 범위에서 합계가 맞는 난이도 배분을 무작위로 선택합니다. 적응형 난이도 변경은 없습니다.
- LEVEL/PROMOTION 자격은 유형·단계별 **연속 3회(실패 포함)** 점수와 각 회 최소 정답 수를 확인하여 최초 해금하며, 이후 성적과 관계없이 해금 상태를 유지합니다.
- 고급은 최종 단계이며 승급 시험이나 수준평가 합격 기준이 없습니다.

## 서비스에서 AI 기능 실행

사용자 화면을 실행하려면 [전체 파트 실행 가이드](../docs/LOCAL_DEVELOPMENT.md)의 백엔드·프론트를 실행합니다. Java 계산 소스는 Maven 빌드에 포함됩니다. 별도 Python AI 웹 서버나 Gradle 서버는 필요하지 않습니다.

- 실제 출제: `AI_APPROVAL_HMAC_KEY`와 `AI_GRADING_APPROVED_DIR`를 백엔드에 설정
- 외부 AI 의미 채점: 추가로 `AI_GRADING_ENABLED=true`, `OPENAI_API_KEY`, `AI_GRADING_MODEL`과 사용 가능한 API 크레딧·한도 필요
- 추천: 저장된 학습 근거를 Java 엔진에서 계산하며 외부 OpenAI 호출 불필요
- 현재 실제 유료 채점은 HTTP 429·크레딧 0을 확인한 뒤 보류. 채점·BKT 통합 검증은 모의 판정 사용

키 입력과 실행은 [AI 실행 절차](../docs/LOCAL_DEVELOPMENT.md#7-ai-파트-실제-진단과-외부-채점), 채점 계약은 [AI 채점 안내](../docs/AI_GRADING_INTEGRATION.md)를 참고합니다. JSON 계약의 `implementationBoundary` 목록에는 초기 작성 당시 상태가 남아 있으므로 현재 완료 범위는 통합 기록·서비스 코드를 기준으로 확인합니다.

## Python 문항 검증·단위 테스트

저장소 루트에서 시작합니다. Python 3.12를 권장하며 전용 가상환경을 저장소 밖에 만듭니다. 아래 경로는 개발 도구용이며 기존 문항 승인 키를 새로 발급하지 않습니다.

Mac/Linux:

```bash
python3 -m venv "$HOME/.config/capstone-team-builder/ai-venv"
"$HOME/.config/capstone-team-builder/ai-venv/bin/python" -m pip install -r AI/python/requirements.txt
"$HOME/.config/capstone-team-builder/ai-venv/bin/python" -m unittest discover -s AI/python/tests -v
```

Windows PowerShell:

```powershell
py -3 -m venv "$HOME\.config\capstone-team-builder\ai-venv"
$capstonePython = "$HOME\.config\capstone-team-builder\ai-venv\Scripts\python.exe"
& $capstonePython -m pip install -r AI/python/requirements.txt
& $capstonePython -m unittest discover -s AI/python/tests -v
```

실제 승인 문항 200개 전체를 검증할 때는 같은 터미널에 AI 담당자가 제공한 **현재 원장과 일치하는 `AI_APPROVAL_HMAC_KEY`**를 설정한 후 실행합니다. 개인 백엔드 설정 파일만 작성해두면 Python 도구가 자동으로 읽지 않으므로 환경변수로 전달해야 합니다.

Mac/Linux:

```bash
"$HOME/.config/capstone-team-builder/ai-venv/bin/python" AI/python/validators/approval_codes.py verify
"$HOME/.config/capstone-team-builder/ai-venv/bin/python" AI/python/validators/validate_question.py AI/data/approved
```

PowerShell:

```powershell
& $capstonePython AI/python/validators/approval_codes.py verify
& $capstonePython AI/python/validators/validate_question.py AI/data/approved
```

모든 문항의 검증 오류가 없고 종료 코드가 0인지 확인합니다. 실패를 우회하기 위해 새 키를 만들거나 승인 JSON·원장을 수정하지 않습니다. Excel 변환·문항 추가·재승인은 별도 검수 작업이며 일반 실행에 필요하지 않습니다.

## Java BKT·평가·추천 테스트

JDK 17과 Gradle Wrapper를 사용합니다. 저장소 루트에서 Mac/Linux:

```bash
cd AI/java
sh gradlew test --no-daemon
```

PowerShell:

```powershell
cd AI/java
.\gradlew.bat test --no-daemon
```

Mac의 wrapper 파일에 실행 권한이 없어도 위 `sh gradlew` 방식으로 실행할 수 있습니다. 첫 실행은 Gradle·의존성을 다운로드합니다. 출력은 Windows의 LOCALAPPDATA 또는 Java 임시 폴더 아래 `CapstoneAI/java-build`에 저장됩니다. `test-results/test`와 `reports/tests/test`에서 결과를 확인합니다.

2026-12-05 통합 검증에서 Java 71개·Python 63개가 통과했습니다. 메일·유료 모델을 호출한 평가 결과와 구분합니다. 백엔드까지 확인하려면 승인 키를 설정한 별도 H2 테스트 터미널의 backend 폴더에서 `mvn test`를 실행합니다.

## 2026-11-23 3종 추천 통합 사항

- 확정 규칙: `specs/recommendation-policy.json`; 프로젝트 변경·구현 경계: `../docs/AI_RECOMMENDATION_SPEC_2026-11-23.md`.
- `java/src/main/java/com/capstone/ai/recommendation/RecommendationEngine.java`: 단계 `order` 1~4, 평균/최고 P(L), 파이썬 기초 전체 P(L) 변화 횟수에 기반한 독립 추천 계산.
- Spring 팀 백엔드에서는 빌드 시 AI Java 소스를 포함하여 추천 계산기를 재사용하며, 사용자별 BKT 관측값이 없으면 가상 추천을 반환하지 않습니다.
- 승인 문항 200개는 저장·검증을 완료했습니다. 평가 회차→답안→채점 시도→확정 관측값의 DB 저장을 연결했습니다. 실제 학습 데이터가 없으면 추천은 제공되지 않습니다.

## 구현 경계

- MULTIPLE_CHOICE는 THREE_CHOICE/FIVE_CHOICE 하위 타입과 RIGHT/WRONG_ANS_* 슬롯을 사용합니다. DIRECT/RANDOM 배치가 가능하며 실제 정답 위치는 학생 응답에 노출하지 않습니다.
- 문항 유형은 `MULTIPLE_CHOICE`(3·5지선다)와 `SHORT_ANSWER` **두 가지뿐**입니다. 이전 `OUTPUT`은 제거했습니다. Python 코드의 출력 결과를 적는 문제도 `SHORT_ANSWER`의 기본 `EXACT` 규칙을 사용합니다.
- `SHORT_ANSWER`에는 **필수 ANSWER_RULE**을 작성합니다. Excel G열 `EXACT`는 정확 비교; 그 외에는 G열의 필수 단어·H열 평가 요소를 함께 갖는 `AI_REVIEW`입니다.
- 1~3단계는 Python/Java 로컬 비교·필수 단어 검사, 4~5단계는 Spring 백엔드의 외부 AI 의미 평가, 6단계는 두 평가가 모두 통과했을 때 정답 확정합니다. 외부 API 실패/불확실은 `NEEDS_REVIEW`로 처리하며 BKT에 반영하지 않습니다. `code`와 `testCases`는 필요한 문항에서만 사용합니다.
- 사용자 요청에 따라 200문항의 승인 JSON·각 6자리 `APPROVED_CODE`·HMAC 서명 검증 기록을 생성했습니다. 승인 원장에는 각 문항의 본문 SHA-256·코드·검수 근거·발급시각·서명이 기록됩니다. 키는 Git 저장소 밖에 보관합니다. 6자리 코드 자체는 암호학적 인증 수단이 아닙니다.
- Python 검증은 JSON 구조·문법·중복 확인이며 임의 코드를 실행하지 않습니다. 외부 AI 채점의 운영 설정과 승인 조건은 `../docs/AI_GRADING_INTEGRATION.md`에 문서화했습니다.
- Java `AssessmentSession`은 승인 문항을 **전달받았다고 가정**한 평가 계산 엔진입니다. 문항은행 선택·승인 검증·DB 트랜잭션은 Spring 백엔드의 학습진단 저장 계층에서 처리합니다.
- 단계별 계산 모델과 DB의 회차·풀이·BKT 관측 저장을 연결했으며, 확정 참가자의 학습 상태로 멘토·멘티 역할을 계산합니다.
- 세부 정책 및 제약은 `specs/DECISIONS.md`를 참고하세요. 프론트 단계별 P(L) API 계약 변경은 2026-11-20 팀 협의로 이월했습니다.

AI 담당자 원본 작업은 `juhyeong-AI` 브랜치에 있습니다. 2026-12-05 최종 통합 작업은 `soohwan`에서 진행했으며 원본 AI 브랜치는 변경하지 않았습니다.
