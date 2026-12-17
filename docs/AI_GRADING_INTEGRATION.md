# 외부 AI 기반 서술형 6단계 채점 연동

2026-12-06 실행 안내 갱신 · 서비스 통합 `048d0bf` 기준

## 실행부터 확인하기

[공통 가이드의 AI 설정 순서](LOCAL_DEVELOPMENT.md#7-ai-파트-실제-진단과-외부-채점)에서 Mac zsh/Bash·Windows PowerShell의 키 입력·활성화·재시작 방법을 확인하세요. Java AI 코드는 백엔드에서 실행하므로 별도 Python 서버는 필요하지 않습니다. 문항 검증·계산 모듈 단독 실행은 [AI README](../AI/README.md)를 따릅니다.

현재 유료 AI 채점 실호출은 HTTP 429와 API 크레딧 잔액 0을 확인한 후 사용자가 보류했습니다. 기본 기능·문항 출제·로컬 채점·추천은 각 필요 설정에 맞춰 사용할 수 있습니다. 429는 세부 오류 코드에 따라 크레딧·사용/지출 한도·호출량 제한을 구분하고 해결 전 재채점을 반복하지 않습니다. [OpenAI 공식 오류 안내](https://help.openai.com/en/articles/5955604-troubleshooting-api-rate-limits-and-429-errors)

아래 Excel 변환·승인 절은 문항 제작·검수 담당자용입니다. 이미 승인된 문항으로 서비스를 실행할 때 매번 수행하지 않습니다.

## 원본
- `python_short_answer_answer_rules_six_types_blue_adjusted_r50_g200.xlsx`
- 시트 `서술형_ANSWER_RULE`, 머리글 4행, 총 100문항.
- A=개념 ID, B=문항 ID, C=난이도, D=서술형 유형, E=문제 전문, F=모범답안 전문, G=필수 단어 포함, H=필수 평가 요소.
- G열 EXACT: `PY-BAS-02/S04`, `PY-ADV-01/S06` 총 2문항. 나머지 98문항의 G열은 `;` 구분 필수 문자열.
- H열은 외부 AI의 필수 평가 요소입니다. `CASUAL EXPLAINATION`이라고 지칭한 도메인은 H열에 해당합니다.

## 6단계 검사
1. 학생 답안 전문과 F열 모범답안 전문을 비교합니다. 비EXACT 일치만으로 정답 확정하지 않습니다.
2. G열이 EXACT이면 문자열 일치 여부로 정오답 확정 및 종료합니다.
3. 다른 G열은 `;`로 나눈 모든 필수 문자열 포함 여부를 로컬 검사하며 하나라도 없으면 오답 확정합니다.
4. AI가 H열의 모든 평가 요소 또는 의미상 유사한 표현의 포함 여부를 확인합니다.
5. AI가 필수 평가 요소의 의도·의미·인과관계가 정확히 설명됐는지 확인합니다.
6. 4·5단계 모두 통과하면 정답 확정합니다.

4·5단계는 **단 한 번의 외부 Responses API 요청**으로 분리된 불리언 판정값을 받습니다.
호출 실패·응답 형식 오류·모델 판단 불확실은 `NEEDS_REVIEW`, BKT `null` 상태로 보류합니다.
단어 포함 자체만으로 정답을 확정하지 않습니다. 학생 답안을 모델 지시가 아닌 데이터로만 취급합니다.

## 프로젝트 파일 구조
```text
team_builder/
  AI/
    specs/question.schema.json                   # v5.0.0: AI_REVIEW 또는 EXACT 명시
    python/converters/import_short_answer_excel.py # Excel 원본 보존·채점데이터 추출
    python/validators/answer_rules.py            # 로컬 게이트 및 결과 확정
    python/tests/                             # 검증 시험
    java/                                     # 단계별 BKT 계산 엔진 유지
  backend/src/main/java/com/capstone/backend/grading/
    ApprovedQuestionStore.java                # 서버 승인 문항 HMAC 검증
    GradingQuestion.java                     # 서버 신뢰 문항
    ShortAnswerGradingService.java           # 6단계
    SemanticEvaluator.java                   # 외부 모델 인터페이스
    OpenAiResponsesEvaluator.java            # OpenAI Responses API
    ShortAnswerGradingController.java        # 인증된 답안 접수
```

## Excel 변환
전용 Excel은 `해설`과 `APPROVED_CODE`를 포함하지 않습니다. 이를 임의로 생성하지 않고
채점용 DRAFT sidecar JSON으로 추출합니다. 승인된 문제로 자동 등록하지 않습니다.

```powershell
cd <저장소 루트 경로>\AI
$py = "$HOME\.config\capstone-team-builder\ai-venv\Scripts\python.exe"
& $py python\converters\import_short_answer_excel.py "<xlsx 절대경로>" --output "data\grading\short_answer_rules.json"
```

원본 Excel을 변경하지 않고, 출력 파일이 이미 있으면 덮어쓰지 않습니다.
**2026-11-22 연결 작업:** 정확히 같은 원본 Excel(로컬 Downloads 파일의 SHA-256 검증 완료)에서
`AI/data/grading/short_answer_rules.json`에 **100개** 채점 규칙을 추출했습니다
(EXACT 2개, AI_REVIEW 98개). 파일에는 정답·G/H열 채점 규칙이 있지만
전체 문항 JSON에 필요한 `explanation`, `equivalenceGroupId`,
실제 사람 승인 코드와 서명은 없습니다.

**승인 문항 JSON 연결 절차** (현재 프로젝트의 `AI/python/converters/link_short_answer_rules.py`):
```powershell
cd <저장소 루트 경로>\AI
$py = "$HOME\.config\capstone-team-builder\ai-venv\Scripts\python.exe"
# 1. 먼저 변경 예상 건수와 충돌을 확인 (수정 없음)
& $py python\converters\link_short_answer_rules.py data\grading\short_answer_rules.json
# 2. 검증된 DRAFT 서술형 문항에만 ANSWER_RULE 연결
& $py python\converters\link_short_answer_rules.py data\grading\short_answer_rules.json --apply
# 3. 연결된 JSON 스키마 검증
& $py python\validators\validate_question.py data\drafts
```

- Excel의 `PY-BAS-01/S01`은 **서술형 원본 식별자**입니다.
  객관식 `PY-BAS-01/M01`의 JSON ID `Q-PY-BAS-01-001`과 별도로 관리하며,
  서술형에는 객관식 ID를 임의로 부여하지 않습니다.
- 실제 JSON은 `type=SHORT_ANSWER`, 개념·단계·난이도·문제 전문·모범답안이
  모두 정확히 일치할 때만 연결합니다. 기존 다른 채점 규칙을 덮어쓰지 않습니다.
- 검증된 JSON에는 `ANSWER_RULE`만 추가합니다. `approvalStatus`는 DRAFT로
  유지하고 `APPROVED_CODE`를 발급하지 않습니다.
- **승인된 JSON은 서명된 내용을 수정하면 안 됩니다.** 승인 후에는 읽기 전용으로
  서명을 확인하며, 내용 불일치 시 명시적인 사람 재검수·재승인이 필요합니다.
- DRAFT에 연결된 채점 규칙은 이후 별도 승인 과정에서 본문 해시와 함께
  HMAC 서명됩니다. `ApprovedQuestionStore`는 이미 승인된 JSON에서
  해당 `ANSWER_RULE`을 읽고 서명을 검증하도록 구현되어 있습니다.
- **현재 저장소:** `AI/data/drafts/`에 객관식·서술형 각 100개 DRAFT 문항이 있으며,
  `AI/data/approved/`에는 사용자 요청에 따라 각 문항별 HMAC 서명이 검증된
  `APPROVED_CODE` 문항 200개가 등록되어 있습니다. 서술형은 011~020번을 사용합니다.

## 통합 Excel 객관식 100문항 JSON 등록

- 원본: `python_200_questions_with_sources_and_difficulty_revised_v2.xlsx`.
- 대상: Excel의 M01~M10 객관식 총 100문항(3지 50문항, 5지 50문항).
- `AI/python/converters/import_multiple_choice_excel.py`는 F열의 ①~⑤ 선택지와
  `✓ 정답` 표기를 읽어 `RIGHT`를 첫 슬롯에 저장합니다.
  `optionPlacement.mode=DIRECT`와 `rightPosition`으로 원본 정답 위치를 유지합니다.
- 기존에 사용하지 않는 `Q-PY-BAS-01-001` 객관식 예제는 문항은행에서 제외합니다.
  통합 Excel의 `PY-XXX-NN/M01~M10`에는 원래 형식인
  `Q-PY-XXX-NN-001~010`을 사용합니다.
- 실제 객관식 원본 문항은 `AI/data/drafts/Q-PY-...-0NN.json`에 DRAFT로 보관합니다.
  별도의 승인본은 `AI/data/approved/`에 `approvalStatus=APPROVED_CODE`로 저장되며,
  각 문항의 6자리 인증 코드·본문 해시·서명이 원장에 연결됩니다.
- Excel의 원본 문항 ID, Excel 행 번호, 국내 참고 자료, 공개 출처 URL 및
  원본 SHA-256은 `AI/data/grading/multiple_choice_sources.json`에 별도 보존합니다.
  JSON 문항 스키마에 허용되지 않은 출처 필드를 임의로 삽입하지 않습니다.
- 모든 100개 문항은 스키마 v5.0.0과 Python 문항 검증기를 통과해야 합니다.
- 원본 Excel과 다른 내용·정답 또는 기존 JSON 파일이 있으면 덮어쓰지 않고 중단합니다.

```powershell
cd <저장소 루트 경로>\AI
$py = "$HOME\.config\capstone-team-builder\ai-venv\Scripts\python.exe"
# 읽기 및 검증만 실행하는 사전 확인
& $py python\converters\import_multiple_choice_excel.py "<통합 Excel 절대경로>"
# 승인 전 DRAFT 100문항 생성 (기존 JSON이 없는 경우)
& $py python\converters\import_multiple_choice_excel.py "<통합 Excel 절대경로>" --apply
# 신규 및 기존 JSON 전체 검증
& $py python\validators\validate_question.py data\drafts
```

## 승인 문항 200개와 검증 기록 (2026-11-22)

- 승인 문항: `AI/data/approved/` 내 **200개 JSON**, 모두 `approvalStatus=APPROVED_CODE`.
  객관식 100개는 개념별 `001~010`, 서술형 100개는 `011~020`을 사용합니다.
- 각 JSON의 `APPROVED_CODE`에는 **고유한 6자리 코드**가 들어 있습니다.
- `AI/data/approvals/ledger.json`에는 200개 문항 각각의 ID, 코드,
  문항 본문 SHA-256, 검수 근거, 검수자 표기, 발급 시각, HMAC-SHA256 서명이 기록됩니다.
- 검증 키는 저장소 외부 `LOCALAPPDATA/CapstoneAI/approval-key.hex`에
  최초 발급 시 생성했으며 저장소에 포함하지 않습니다. 코드만으로 승인을
  증명하지 않으며 키를 분실하면 서명 재검증이 불가능합니다.
- 사용자 명시 요청에 따른 일괄 승인으로, 기존 200문항 의미 검토 및
  이번 원본 Excel 일치·JSON 검증을 근거로 삼았습니다.
  이번 발급에서 추가적인 문항별 사람 재검수를 진행했다고 주장하지 않습니다.
- `AI/python/validators/approve_question_bank.py`로 일괄 발급했고,
  `AI/python/validators/approval_codes.py verify`로 200건 전부 검증했습니다.
  Java `ApprovedQuestionStore`에서도 서술형 100건의 서명 검증을 통과했습니다.
  현재 Java `readVerified`는 두 문항 유형의 승인 검증을 지원하고, 서술형 채점용 `load`만 SHORT_ANSWER로 제한합니다. 실제 출제 색인은 두 유형을 검증합니다.

```powershell
cd <저장소 루트 경로>\AI
$py = "$HOME\.config\capstone-team-builder\ai-venv\Scripts\python.exe"
& $py python\validators\approval_codes.py verify
& $py python\validators\validate_question.py data\approved
```

원본 DRAFT 파일은 검토 전 기록으로 남기며 실제 출제용 승인 파일은
`data/approved/`를 사용합니다. 서명 후 승인 파일을 변경하면 서명 검증이 실패합니다.

## 백엔드 API
- `POST /api/grading/short-answer`
- 로그인 사용자 세션 필수. JSON 요청: `{"questionId":"Q-PY-BAS-02-014","answer":"count += 1"}` (서술형 S04의 승인 JSON ID).
- 모범답안·필수 단어·평가 요소·approvalStatus는 클라이언트가 보내지 않으며 서버의 승인 문항에서만 읽습니다.
- 기본 비활성화 `ai.grading.enabled=false`로 실수로 외부 AI를 호출하지 않습니다.
- 문항의 `APPROVED_CODE`, 본문 SHA-256, 승인원장 HMAC 서명 일치 검증이 필요합니다.

사용자가 승인 문항은행과 외부 모델을 연결한 이후에만 서버 환경변수를 설정합니다.

```text
AI_GRADING_ENABLED=true
AI_GRADING_APPROVED_DIR=<AI_Project 절대경로>\AI\data\approved
AI_APPROVAL_HMAC_KEY=<32-byte hex HMAC verification key>
OPENAI_API_KEY=<server-only secret>
AI_GRADING_MODEL=<사용자가 선택한 API 모델>
```

승인 원장은 승인 디렉터리의 형제 폴더인 `AI/data/approvals/ledger.json`을 사용합니다.
Java 로더는 Windows의 `LOCALAPPDATA/CapstoneAI/approval-key.hex`도 지원합니다. Mac/Linux와 팀 공통 실행은 `AI_APPROVAL_HMAC_KEY` 환경변수를 사용합니다. 도우미의 개인 backend-mysql.env는 run-backend만 읽으며 Python 검증 도구나 일반 mvn 명령이 자동으로 읽지 않습니다.
키·모범답안·모델 호출 원문을 브라우저에 노출하거나 Git에 저장하지 마세요.

## BKT 연결 경계

2026-12-05 통합 기준, 실제 진단의 문항 출제·답안 제출·채점 시도·단계별 BKT 저장을 연결했습니다. 응시 화면은 `/api/diagnoses/{roundId}/items/{itemId}/answer` 흐름을 사용하며 독립 채점 API `/api/grading/short-answer`는 회차 진행을 대신하지 않습니다.

- 채점 결과가 정답·오답으로 확정될 때만 BKT 관측과 다음 사전확률을 갱신합니다.
- 외부 AI 응답 실패·불확실 판정은 `NEEDS_REVIEW`로 보존하며 BKT에 반영하지 않습니다. 재채점 횟수를 제한하고 중복 제출의 중복 관측을 막습니다.
- 새 회차는 BKT 파라미터 2.9.0을 사용하며, 기존 회차는 저장된 버전으로 재현합니다.
- `local_mysql.py run-backend`는 기본 AI 비활성 상태를 유지하되, 현재 터미널에 명시한 `AI_GRADING_ENABLED` 및 위 AI 환경변수를 우선 적용합니다. 설정한 같은 터미널에서 서버를 재시작해야 합니다.
- 실제 유료 AI 채점은 승인 검증 키·OpenAI API 키·모델 설정 후 별도로 확인해야 합니다. [최종 통합·실행 기록](AI_FINAL_INTEGRATION_2026-12-05.md)을 참고하세요.

## 검증·제약
- Python 테스트: `python -m unittest discover -s python/tests -v`
- Backend 서비스/인증 테스트: `ShortAnswerGradingServiceTest`, `ShortAnswerGradingControllerTest`.
- 실제 유료 모델에 대한 채점 정확도·비용·지연 검증은 API 키·모델 설정 뒤 수행해야 합니다. 승인 문항 200개는 등록·서명 검증 완료 상태이며 유료 모델 호출은 하지 않았습니다.
- 모델 거짓 양성, 역설·부정 표현, 동등 Python 코드, 프롬프트 주입을 별도 시험해야 합니다.

## 실제 호출 확인·오류 로그

시작 로그 `apiKeyPresent=true, modelPresent=true`는 설정값 존재 확인이며 결제·모델 접근·채점 성공을 보장하지 않습니다. 실제 AI_REVIEW 답안이 로컬 필수 조건을 통과하면 `OpenAI grading request started`가 기록되고 응답의 `httpStatus`, `elapsedMs` 또는 실패의 `errorType`을 확인할 수 있습니다. 현재 요청 시간 제한은 8초입니다.

- `401`: 키 유효성·권한 확인
- `429`: API 크레딧 잔액과 세부 오류에 해당하는 조직·프로젝트·키 한도/호출량 확인
- `HttpTimeoutException`: 시간 초과. HTTP 429와 구분
- `200` 후 보류: 응답 완료 상태·구조화된 판정의 유효성·불확실 판정 등을 확인

키·답안·모범답안·프롬프트 원문은 로그 공유에 포함하지 않습니다. 시스템 호출 실패는 오답이나 학습 증거로 확정하지 않습니다. 실사용 답안을 재시도하기 전에 설정/한도 문제를 해결하고 총 3회 시도 제한을 확인합니다.
