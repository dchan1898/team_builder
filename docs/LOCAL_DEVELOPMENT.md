# 전체 파트 로컬 실행 가이드

2026-12-06 · 통합 소스 `048d0bf` 기준 · 프론트/백엔드·데이터·인증/보안·AI·문서 담당 공통

## 1. 무엇을 실행하면 되는가

일반적인 서비스 확인에는 **MySQL + Spring 백엔드 + Vite 프론트**가 필요합니다. Java AI 계산 코드는 백엔드 빌드에 포함됩니다. 별도 Python AI 서버·채팅 서버·Gradle 서버를 띄우지 않습니다. Python은 문항 검증·데이터 입력·개발용 MySQL 도우미에 사용합니다.

| 확인할 범위 | 필요한 추가 설정 |
|---|---|
| 가입·로그인·프로필·스터디·참여·문의 | MySQL 또는 H2, 실제 서버 프론트 모드, local 또는 smtp 인증 발송 모드 |
| 실제 학교 이메일 인증 | 발송용 Gmail·16자리 앱 비밀번호, smtp 모드 |
| 실제 문항 출제·객관식·정확 비교 서술형 | 승인 JSON·원장과 일치하는 `AI_APPROVAL_HMAC_KEY` |
| AI 의미 판정 서술형 | 위 승인 설정 + `AI_GRADING_ENABLED=true`, `OPENAI_API_KEY`, `AI_GRADING_MODEL`, 사용 가능한 API 크레딧·한도 |
| 수준·멘토·주제 추천 | 실제 학습 상태와 후보 스터디 구성원들의 학습 근거. 외부 모델 호출은 필요 없음 |

기본 기능부터 확인하고 SMTP·진단·유료 AI를 순서대로 추가할 수 있습니다. 현재 유료 AI 채점은 API 429 및 크레딧 잔액 0 확인 후 사용자가 보류했습니다. 해당 부분을 건너뛰고 나머지를 진행할 수 있습니다.

## 2. 설치와 프로젝트 준비

- Git, VS Code, JDK 17, Maven 3.x
- Node.js 22.13 이상인 22.x와 npm
- MySQL 도우미 사용 시 Docker Desktop, Python 3. AI Python 도구는 Python 3.12 권장

```bash
java -version
mvn -v
node -v
npm -v
python3 --version
docker version
```

Windows에서는 Python 명령을 `py -3 --version`, 아래의 `python3`를 `py -3`로 바꿉니다. Docker Desktop이 실행돼 있어야 서버 정보까지 확인됩니다. `mvn -v`에 표시된 Java도 17인지 확인합니다.

VS Code에서 `team_builder` **전체 폴더**를 엽니다. `backend`는 `../AI/java/src/main/java`를 함께 빌드하므로 폴더 하나만 따로 받지 않습니다. 소스 기준 브랜치는 현재 `soohwan`입니다. 자신의 미커밋 작업을 정리한 뒤 필요한 브랜치에서 최신 코드를 받습니다. 작업 파일을 버리는 명령이나 강제 덮어쓰기는 필요하지 않습니다.

이 문서에서 **루트**는 `frontend`, `backend`, `AI`, `docs`가 함께 보이는 폴더입니다. 각 새 터미널을 루트에서 시작하세요. 수환님 Mac의 루트 이동 예시는 아래와 같습니다. 다른 PC에서는 본인 경로를 사용합니다.

```bash
cd /Users/kimsoohwan/capstone/team_builder
```

`mvn`은 backend, `npm`은 frontend에서 실행합니다. 도우미는 루트에서 `python3 backend/scripts/local_mysql.py ...`로 실행합니다. 서버가 시작되면 터미널을 켜두고, 다음 서버는 **새 터미널**에서 실행합니다.

## 3. 데이터 파트: MySQL 준비

Docker Desktop을 켜고 루트의 터미널 1에서 실행합니다.

```bash
python3 backend/scripts/local_mysql.py setup
```

최초 실행에 필요한 이미지·패키지를 내려받습니다. MySQL 8.4.8, DB `capstone_study_db`, 앱 계정 `capstone_study_app`을 구성하고 비밀번호는 자동 생성합니다. 기본 MySQL 포트는 3306, 백엔드는 8080입니다.

설정은 Git 밖의 `~/.config/capstone-team-builder/`에 저장합니다. Windows에서도 Python 홈 폴더 아래 `.config/capstone-team-builder/`를 사용합니다. `CAPSTONE_LOCAL_CONFIG_DIR`를 별도 설정했다면 그 경로를 사용합니다.

- `mysql-container.env`: Docker MySQL 초기 비밀번호·계정 설정
- `backend-mysql.env`: 백엔드 DB 주소·비밀번호·프로필·포트 설정
- 컨테이너 `capstone-study-mysql`, 볼륨 `capstone-study-mysql-data`

새 DB에는 000 기본 테이블 → 001 진단 저장 → 002 채점/BKT → 003 로컬 적용 이력 → 004 실제 진단 출제 시드 → 005 학교 인증 구조를 준비합니다. 기존 설정·볼륨이 있으면 유지하고 004·005 적용 상태를 검사합니다.

처음부터 포트를 다르게 만들 때만 아래를 사용합니다.

```bash
python3 backend/scripts/local_mysql.py setup --db-port 3307 --backend-port 18081
```

이미 설정 파일이 있으면 setup의 포트 인자는 기존 값을 바꾸지 않습니다. 실행 중인 다른 서버의 포트를 임의로 종료하지 말고 본인의 설정을 확인하세요.

상태 확인:

```bash
python3 backend/scripts/local_mysql.py status
```

기존 DB 갱신, 수동 MySQL, 별도 검증 DB는 [데이터 파트 안내](DATABASE_SETUP.md)를 따릅니다. 공용 DB 서버는 구성하지 않았으므로 팀원 계정·게시글·진단 기록은 각 PC에 저장됩니다.

## 4. 백엔드: 기본 기능 실행

같은 터미널 1에서 실행합니다.

```bash
python3 backend/scripts/local_mysql.py run-backend --auth-mode local
```

`Started BackendApplication`이 표시되면 요청을 기다리는 상태입니다. 로그가 더 나오지 않아도 서버가 종료된 것은 아닙니다. 기본 API 주소는 `http://localhost:8080`입니다. 루트 경로 `/`에 화면이 없거나 인증 오류가 나도 프론트 페이지가 없는 것이 원인일 수 있습니다. 웹 화면은 Vite 주소로 엽니다.

`local`은 이메일 대신 백엔드 터미널에 인증 코드를 표시합니다. 실제 학교 이메일 주소를 입력해야 하며 대학 도메인 검사는 동일하게 적용됩니다. 이 모드는 개인 개발용입니다.

MySQL 도우미는 저장된 DB 환경변수를 읽고 `mysql` 프로필·`ddl-auto=validate`를 사용합니다. 일반 `mvn spring-boot:run`은 도우미의 개인 설정 파일을 자동으로 읽지 않습니다.

### Docker 없이 H2로 임시 실행

MySQL/prod 관련 환경변수가 없는 새 터미널에서:

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

기본 포트는 8080입니다. H2는 메모리 DB이므로 백엔드 재시작 시 데이터가 초기화됩니다. `local`/`smtp` 발송 모드 없이 서버만 시작하면 가입·재전송은 503으로 실패합니다.

## 5. 프론트: 화면 열기와 저장 반영

새 터미널 2를 루트에서 열고 frontend로 이동합니다.

```bash
cd frontend
```

처음에 `.env`가 없을 때만 복사합니다. Mac/Linux:

```bash
if [ ! -f .env ]; then cp .env.example .env; fi
```

Windows PowerShell:

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

`.env`를 VS Code에서 열고 아래 두 값을 확인합니다. 기존 파일에 다른 설정이 있다면 덮어쓰지 말고 이 값만 수정합니다.

```dotenv
VITE_USE_MOCK_API=false
VITE_API_BASE_URL=
```

```bash
npm ci
npm run dev
```

[http://localhost:5173/main](http://localhost:5173/main)을 엽니다. `VITE_API_BASE_URL`이 비어 있으면 `/api`가 Vite 프록시를 통해 기본 백엔드 8080으로 전달됩니다. `localhost` 주소를 일관되게 사용하세요.

VS Code에서 `frontend/src` 파일을 수정하고 저장하면 Vite가 화면을 갱신합니다. 저장할 때마다 npm 명령을 다시 실행하지 않습니다. `.env`, 프록시·포트 설정, 패키지 의존성 변경은 프론트를 재시작합니다. lockfile 변경 후에는 서버를 끄고 `npm ci`를 다시 실행합니다.

### 현재 수환님 PC 또는 다른 포트

현재 PC: DB **3307**, SMTP 백엔드 **18081**, 프론트 **5174**. 백엔드 터미널에서 아래 실행 명령을 사용합니다. 실제 메일은 다음 절의 SMTP 환경변수가 필요합니다. 콘솔 코드로 확인하려면 `smtp` 대신 `local`을 선택합니다.

```bash
python3 backend/scripts/local_mysql.py run-backend --auth-mode smtp --run-port 18081
```

프론트는 frontend 폴더의 별도 터미널에서 실행합니다. 기존 `.env`의 직접 API 주소를 이 실행에서는 빈 값으로 덮어쓰고 프록시를 사용합니다.

Mac/Linux:

```bash
VITE_API_BASE_URL='' CAPSTONE_API_PROXY_TARGET=http://localhost:18081 npm run dev -- --host 127.0.0.1 --port 5174
```

Windows PowerShell:

```powershell
$env:VITE_API_BASE_URL = ''
$env:CAPSTONE_API_PROXY_TARGET = 'http://localhost:18081'
npm run dev -- --host 127.0.0.1 --port 5174
```

[http://localhost:5174/main](http://localhost:5174/main)을 엽니다. 기본값으로 돌아갈 때는 새 터미널을 사용하거나 해당 프론트 환경변수를 해제합니다. `CAPSTONE_API_PROXY_TARGET`은 Vite 프로세스 환경변수로 전달해야 하며 단순히 `.env`에 적기만 해서는 현재 설정 코드가 읽지 않습니다.

`VITE_USE_MOCK_API=true` 또는 생략 시 일부 기능은 브라우저 모의 저장소를 사용합니다. 팀 연동·MySQL·학교 인증 확인에는 반드시 false를 사용합니다. 개발 프록시는 `npm run dev`에 있으며 `npm run preview`는 같은 API 연결을 제공하지 않습니다.

## 6. 인증·보안 파트: 실제 학교 메일

메일 발송용 개인 Gmail과 가입자의 학교 이메일을 구분합니다. 발송용 Gmail은 2단계 인증을 설정하고 [Google 앱 비밀번호](https://myaccount.google.com/apppasswords)를 발급합니다. 일반 Google 로그인 비밀번호가 아닌 **16자리 앱 비밀번호**를 사용합니다. [Google 안내](https://support.google.com/accounts/answer/185833?hl=ko)

백엔드 터미널에서 Ctrl+C로 서버를 종료합니다. **같은 터미널**에 설정하고 다시 실행합니다. Mac 기본 zsh는 각 read 명령을 실행한 뒤 입력 안내에 값을 붙여넣고 Enter를 누릅니다.

```zsh
read -r 'MAIL_USERNAME?앱 비밀번호를 발급한 Gmail 주소: '
```

```zsh
read -r -s 'MAIL_PASSWORD?Gmail 앱 비밀번호: '; echo
```

입력 중 비밀번호가 보이지 않는 것이 정상입니다. 입력 후:

```zsh
export MAIL_USERNAME
export MAIL_PASSWORD="${MAIL_PASSWORD//[[:space:]]/}"
python3 backend/scripts/check_smtp.py --authenticate
```

Bash의 read는 `read -r -p 'Gmail 주소: ' MAIL_USERNAME`, `read -r -s -p '앱 비밀번호: ' MAIL_PASSWORD; echo`를 사용하고 export·점검 명령은 같습니다.

Windows PowerShell:

```powershell
$env:MAIL_USERNAME = Read-Host '앱 비밀번호를 발급한 Gmail 주소'
$mailSecret = Read-Host 'Gmail 앱 비밀번호' -AsSecureString
$env:MAIL_PASSWORD = ([System.Net.NetworkCredential]::new('', $mailSecret).Password) -replace '\s', ''
py -3 backend/scripts/check_smtp.py --authenticate
```

점검 도구는 메일을 보내지 않고 Google 로그인만 검사합니다. 성공하면 루트에서:

```bash
python3 backend/scripts/local_mysql.py run-backend --auth-mode smtp
```

현재 PC는 위 명령 끝에 `--run-port 18081`을 추가합니다. Windows는 `python3`를 `py -3`로 바꿉니다.

| 대학 선택 | 허용 이메일 도메인 |
|---|---|
| KNUT / 한국교통대학교 | `ut.ac.kr`, `a.ut.ac.kr` |
| KONKUK_GLOCAL / 건국대학교 글로컬캠퍼스 | `kku.ac.kr` |

가입 → 인증 화면 → 가장 최근 6자리 코드 입력 → 인증 완료 → 다시 로그인합니다. 코드는 5분 유효, 재전송은 60초 간격, 오입력은 최대 5회입니다. local 모드면 터미널에서, smtp 모드면 학교 메일 받은편지함·스팸함에서 확인합니다.

기존 회원은 자동 인증하지 않습니다. 기존 학교 계정은 로그인 후 인증 대기 화면에서 재전송하고 인증합니다. 일반 이메일·공개 합성 계정은 인증할 수 없으므로 별도 계정 이전 협의가 필요합니다. CSRF는 모든 프로필에서 사용하며 프론트가 자동으로 토큰을 전달합니다. 예전 `VITE_PRODUCTION_CSRF` 설정은 필요하지 않습니다.

## 7. AI 파트: 실제 진단과 외부 채점

### 승인 문항 출제에 필요한 설정

승인 JSON 200개와 `AI/data/approvals/ledger.json`은 소스에 있습니다. 키는 Git에 없습니다. AI 담당자가 제공한 **현재 문항 원장과 일치하는 64자리 16진수 승인 검증 키**를 사용합니다. 새 키 생성이나 기존 문항의 임의 재서명은 실행 준비에 필요하지 않습니다.

수환님 PC에는 키와 승인 문항의 절대 경로를 개인 `backend-mysql.env`에 연결했고 200개 전체를 검증했습니다. 이 개인 설정은 팀원 PC로 자동 전달되지 않습니다. 다른 팀원은 백엔드를 실행할 터미널에 설정합니다. 루트에서 Mac zsh:

```zsh
read -r -s 'AI_APPROVAL_HMAC_KEY?AI 담당자에게 받은 승인 검증 키: '; echo
```

```zsh
export AI_APPROVAL_HMAC_KEY
export AI_GRADING_APPROVED_DIR="$PWD/AI/data/approved"
```

Bash는 `read -r -s -p '승인 검증 키: ' AI_APPROVAL_HMAC_KEY; echo`를 사용합니다.

Windows PowerShell:

```powershell
$approvalSecret = Read-Host 'AI 담당자에게 받은 승인 검증 키' -AsSecureString
$env:AI_APPROVAL_HMAC_KEY = ([System.Net.NetworkCredential]::new('', $approvalSecret).Password).Trim()
$env:AI_GRADING_APPROVED_DIR = (Resolve-Path 'AI/data/approved').Path
```

설정 후 같은 터미널에서 원하는 local/smtp 모드로 백엔드를 시작합니다. 서버 재시작 시 세션이 초기화되므로 다시 로그인하고 학습진단에서 기초 수준평가를 시작합니다. 서명 검증 실패를 무시해 출제하지 않습니다.

### 외부 AI 의미 채점까지 켜기 — 선택 사항

[OpenAI API 키 관리](https://platform.openai.com/api-keys)에서 만든 **전체 비밀 키**, 사용할 모델 이름, 사용 가능한 API 크레딧·한도가 필요합니다. Gmail 앱 비밀번호·문항 승인 키와 각각 다른 값입니다. [API 크레딧 잔액](https://platform.openai.com/settings/organization/billing/overview)도 확인합니다. ChatGPT/Codex 사용량과 API 과금은 별도로 관리됩니다. [공식 과금 안내](https://help.openai.com/en/articles/9039756-managing-billing-for-chatgpt-and-the-api-platform)

백엔드를 Ctrl+C로 종료한 같은 터미널에서 Mac zsh:

```zsh
read -r -s 'OPENAI_API_KEY?OpenAI API 키 전체 입력: '; echo
```

```zsh
export OPENAI_API_KEY
export AI_GRADING_MODEL='gpt-6.1-terra'
export AI_GRADING_ENABLED=true
```

Bash 입력은 `read -r -s -p 'OpenAI API 키: ' OPENAI_API_KEY; echo`입니다.

Windows PowerShell:

```powershell
$apiSecret = Read-Host 'OpenAI API 키 전체 입력' -AsSecureString
$env:OPENAI_API_KEY = ([System.Net.NetworkCredential]::new('', $apiSecret).Password).Trim()
$env:AI_GRADING_MODEL = 'gpt-6.1-terra'
$env:AI_GRADING_ENABLED = 'true'
```

모델 예시는 현재 코드의 Responses API·엄격한 JSON 출력·reasoning low를 지원하는 [gpt-6.1-terra](https://developers.openai.com/api/docs/models/gpt-6.1-terra)입니다. 팀에서 합의한 다른 모델을 사용한다면 해당 기능 지원·프로젝트 접근 권한을 확인합니다. 실제 모델의 채점 품질을 위 설정만으로 보장하지 않습니다.

같은 터미널에서 백엔드를 다시 시작합니다. 도우미는 터미널에 명시한 AI 설정을 개인 파일보다 우선 적용합니다. 별도 활성화가 없으면 AI 채점은 기본 false입니다.

시작 로그 `apiKeyPresent=true, modelPresent=true`는 값이 읽혔다는 뜻입니다. 실제 호출은 AI_REVIEW 답안이 로컬 조건을 통과했을 때 발생하며 성공 여부는 `httpStatus=200`과 채점 결과로 확인합니다. 객관식·EXACT 서술형은 외부 호출 없이 처리합니다.

외부 호출 실패·불확실은 답안을 보존하고 판정을 보류합니다. BKT에 반영하지 않으며 총 3번의 채점 시도 범위 안에서 재채점할 수 있습니다. 로그의 키·답안·원문 프롬프트는 공유하지 않습니다. 세부 계약은 [AI 채점 문서](AI_GRADING_INTEGRATION.md)를 참고하세요.

유료 AI를 보류하려면 백엔드를 종료한 같은 터미널에서 Mac/Linux `export AI_GRADING_ENABLED=false`, PowerShell `$env:AI_GRADING_ENABLED='false'` 후 재시작합니다. 이미 저장된 보류 답안을 임의 정답·오답으로 바꾸지 않습니다. 새 터미널에서는 SMTP·AI 환경변수를 다시 설정해야 하며, 개인 설정 파일에 저장된 값은 MySQL 도우미를 통해서만 읽습니다.

## 8. 문서·시연 담당: 확인 순서

서로 다른 두 학교 인증 계정을 일반/시크릿 창 또는 별도 브라우저로 사용합니다. 두 창 모두 같은 프론트 주소에 접속합니다.

1. 가입 → 인증 → 로그인 → 프로필 8개 필드 저장 확인
2. 계정 A가 미래 일정·장소·정원 2~4명·학습 방식으로 스터디 작성
3. 계정 B가 모집자에게 1:1 질문, A가 답변 확인
4. B가 참여 신청, A가 수락·거절 확인. B의 내 모임·신청 이력 확인
5. 시작 전 취소 후 확정 인원·모집 상태 변화 확인
6. 승인 키가 있는 환경에서 기초 수준평가 → 풀이 → 채점 → 결과·이력 확인
7. 충분한 학습 근거가 생긴 계정의 추천 유형·기준 단계·순위·이유·필터 확인

신규 계정에 추천이 없거나 상위 단계·승급평가가 잠긴 것은 정상일 수 있습니다. 응시 자격은 서버가 판정하며 한 번 해금된 단계는 유지됩니다. 채팅 문의만으로 자동 신청하지 않습니다. 개설자만 수락·거절, 신청자만 취소할 수 있습니다.

현재 별도 모임 완료·사후 진단 화면, 타이머·그룹 경쟁, 운영 배포는 최종 완료 범위로 표시하지 않습니다. 유료 AI는 실제 성공 결과와 모의 테스트 결과를 구분합니다. 합성 추천 데이터·계정을 실제 학생 학습 결과로 사용하지 않습니다.

## 9. 개발 검증

승인 키를 설정한 **별도 테스트 터미널**을 사용합니다. H2 기본 테스트에는 MySQL/prod 프로필 환경변수가 없어야 합니다. SMTP·OpenAI API 키는 테스트에 필요하지 않습니다. 외부 AI와 메일은 모의 처리합니다.

```bash
cd backend
mvn test
```

루트의 별도 터미널에서 실행 도우미를 검증합니다.

```bash
python3 -m unittest discover -s backend/scripts/tests -v
```

프론트 폴더에서:

```bash
npm run build
npm run lint
npm run check:learning
```

AI Java/문항 검증은 [AI README](../AI/README.md)를 따릅니다. MySQL 전체 테스트는 회원·글을 생성하므로 실사용 DB에 실행하지 않습니다. 매번 새 전용 검증 스키마를 준비하고 [데이터 안내](DATABASE_SETUP.md)의 순서로 실행합니다.

기록된 통합 검증: H2/MySQL 각 61개, AI Java 71개·Python 63개, 도우미 2개, 프론트 검사 통과. 이번 문서 수정은 기존 검증 기록을 정리한 것이며 실제 유료 채점 성공이나 운영 배포 완료를 뜻하지 않습니다.

## 10. 종료와 다음 실행

- 프론트와 백엔드 터미널에서 각각 Ctrl+C
- DB도 중지할 때 루트에서 `python3 backend/scripts/local_mysql.py stop`
- 다음 실행: Docker Desktop → `python3 backend/scripts/local_mysql.py start` → 같은 터미널에 필요한 SMTP·AI 설정 → `run-backend --auth-mode local` 또는 smtp → 다른 터미널에서 frontend의 `npm run dev`

설정·패키지가 바뀌지 않았다면 매번 npm ci나 .env 복사를 하지 않습니다. Docker 볼륨을 지우지 않으면 MySQL 데이터는 남습니다. 개인 환경설정 파일과 DB 볼륨은 함께 보관합니다. 백엔드 재시작 후에는 다시 로그인합니다.

## 11. 오류별 확인

| 현상 | 확인·조치 |
|---|---|
| localhost 연결 거부 | 두 서버 터미널의 실행 여부와 실제 포트 확인. Vite 주소로 접속 |
| 저장한 코드가 안 보임 | 지금 연 VS Code 프로젝트가 서버를 띄운 폴더와 같은지 확인. 파일 저장, Vite 실행, .env 변경 시 재시작 |
| npm EACCES | 오류 경로의 소유권·권한 확인. sudo npm ci로 반복하지 말고 팀에 오류 경로 전달 |
| Windows npm.ps1 차단 | `npm.cmd ci`, `npm.cmd run dev` 또는 Command Prompt 사용 |
| 포트 사용 중 | 기존 서버 터미널에서 종료하거나 run-port·프록시·프론트 포트를 함께 변경 |
| MySQL Access denied / 연결 실패 | Docker·DB 포트·전용 계정·TLS·개인 설정 파일 확인. 데이터 초기화로 해결하지 않음 |
| Schema-validation / 적용 이력 불일치 | 현재 스키마와 마이그레이션 이력 확인. 기존 파일 해시를 바꾸거나 000을 재적용하지 않음 |
| 인증 메일 실패 | smtp 모드·동일 터미널 변수·Gmail 주소/앱 비밀번호 확인. `check_smtp.py --authenticate` 실행 |
| MailAuthenticationException | 일반 Google 비밀번호 대신 발송 계정의 16자리 앱 비밀번호인지 확인 |
| 문항 approval 검증 실패 | 승인 문항 절대 경로·원장·서명과 일치하는 승인 검증 키 확인. 서버 재시작 |
| AI 설정 503 | 활성화·API 키·모델이 실제 서버 프로세스에 전달됐는지 확인 |
| AI httpStatus=401 | API 키의 유효성·권한 확인 |
| AI httpStatus=429 | 원문 응답 세부 코드에 따라 크레딧·지출/사용 한도·호출량 제한 구분. 재채점 반복을 멈추고 해당 항목 해결 |
| AI errorType=HttpTimeoutException | 현재 HTTP 제한 8초 안에 응답이 오지 않음. 계정 한도 오류와 구분하여 모델·지연 점검 |
| 새 프론트에서 응답 계약 오류 | 최신 통합 백엔드도 재시작했는지, 동일 버전인지 확인 |
| 401/403 | 재로그인·학교 인증·CSRF·프론트 주소/프록시 확인. 보호 기능을 끄지 않음 |

429에는 크레딧 소진과 호출량 초과가 모두 포함될 수 있습니다. [공식 오류 안내](https://help.openai.com/en/articles/5955604-troubleshooting-api-rate-limits-and-429-errors)를 참고합니다. 충전·한도 변경만 했다면 이미 실행 중인 서버의 키/모델이 그대로인 경우 재시작이 필수는 아닙니다. 현재 확인된 429 응답은 약 490ms였으므로 해당 요청은 8초 시간 초과로 분류하지 않습니다.

문제 전달 시 OS, 브랜치·커밋, 현재 폴더, 실행 명령, 포트, `httpStatus`/`errorType`만 전달합니다. API 키·앱 비밀번호·쿠키·인증번호·전체 개인 환경설정·답안 원문은 공유하지 않습니다.

## 12. 운영 배포는 별도

위 절차는 로컬 개발·시연용입니다. 공개 서비스에는 HTTPS, 허용 Origin(`security.allowed-origin`), MySQL 백업·마이그레이션, 공용 DB/서버, 프록시·쿠키·요청 제한 운영 정책을 준비해야 합니다. prod는 Secure 쿠키를 사용하므로 단순 HTTP localhost 시연에 그대로 사용하지 않습니다. 콘솔 인증은 prod에서 비활성화됩니다.

민감한 키는 백엔드 프로세스에만 전달합니다. VITE_ 변수는 브라우저에 포함되므로 API 키·DB 비밀번호·승인 검증 키·SMTP 비밀번호를 넣지 않습니다.
