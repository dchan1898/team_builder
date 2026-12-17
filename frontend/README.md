# 스터디 플랫폼 프론트엔드 실행

2026-12-06 · React 19 · TypeScript 6 · Vite 8 · Node.js 22.13 이상인 22.x 권장

전체 흐름은 [공통 실행 가이드](../docs/LOCAL_DEVELOPMENT.md)를 따릅니다. 실제 서버 연동에는 백엔드와 DB가 실행돼 있어야 합니다. AI 기능을 위해 별도 프론트 키를 만들지 않습니다.

## 기본 실행

VS Code에서 저장소 전체를 열고 새 터미널을 루트에서 시작합니다.

```bash
cd frontend
npm ci
```

처음에 `.env`가 없을 때 `.env.example`을 `.env`로 복사합니다. 기존 파일을 덮어쓰지 말고 아래 값만 확인합니다.

```dotenv
VITE_USE_MOCK_API=false
VITE_API_BASE_URL=
```

```bash
npm run dev
```

기본 주소는 [http://localhost:5173/main](http://localhost:5173/main)입니다. `/api` 요청은 Vite가 기본 백엔드 `http://localhost:8080`으로 전달합니다. 포트가 이미 사용 중이면 자동으로 다음 포트를 쓰지 않고 오류를 내므로 서버 터미널을 확인합니다.

## 현재 PC: 백엔드 18081, 프론트 5174

frontend 폴더에서 Mac/Linux:

```bash
VITE_API_BASE_URL='' CAPSTONE_API_PROXY_TARGET=http://localhost:18081 npm run dev -- --host 127.0.0.1 --port 5174
```

Windows PowerShell:

```powershell
$env:VITE_API_BASE_URL = ''
$env:CAPSTONE_API_PROXY_TARGET = 'http://localhost:18081'
npm run dev -- --host 127.0.0.1 --port 5174
```

[http://localhost:5174/main](http://localhost:5174/main)을 엽니다. `VITE_API_BASE_URL`을 비워 같은 출처의 프록시를 사용하고, API 대상은 `CAPSTONE_API_PROXY_TARGET`으로 정합니다. 후자는 현재 Vite 설정에서 프로세스 환경변수로 읽으므로 `.env`에 적기만 해서는 적용되지 않습니다.

직접 API 주소를 입력하는 방식은 쿠키·Origin/CORS 구성을 함께 맞춰야 하므로 팀 로컬 실행은 프록시 방식으로 통일합니다. 허용 Origin 설정은 백엔드의 `security.allowed-origin`입니다.

## 저장한 코드 바로 확인하기

- 실행한 프로젝트와 VS Code에서 수정 중인 프로젝트가 같은 폴더인지 확인합니다. Downloads 복사본과 capstone 저장소를 혼동하지 않습니다.
- `frontend/src` 파일을 수정하고 저장하면 Vite가 반영합니다. 저장할 때마다 npm 명령을 다시 입력하지 않습니다.
- `.env`, 프록시/포트, 패키지 의존성을 바꿨다면 Ctrl+C 후 서버를 다시 시작합니다.
- 처음 설치·lockfile 변경 후에는 서버를 끄고 `npm ci`를 실행합니다. node_modules 권한 오류를 sudo npm ci로 반복하지 않습니다.
- `npm run preview`는 개발용 API 프록시를 제공하지 않으므로 팀 연동 확인에는 `npm run dev`를 사용합니다.

## 주요 화면

| 경로 | 화면 |
|---|---|
| `/main` | 스터디 목록·검색·홈 추천 |
| `/signup`, `/email-verification`, `/login` | 가입·학교 인증·로그인 |
| `/profile` | 프로필 조회·수정 |
| `/post/:id` | 스터디 상세·신청·모집자 문의 |
| `/studies/me` | 내 모임·신청 관리 |
| `/messages` | 1:1 문의 |
| `/diagnosis` | 실제 4단계 응시 자격·수준/승급평가 선택 |
| `/diagnosis/solve?stage=BASIC&mode=LEVEL` | 실제 문항 풀이 |
| `/study-history` | 진단 이력 |
| `/recommendations` | 수준·멘토·주제 추천 탭·기준 단계·필터 |

예전 `/diagnosis/preview`와 `/diagnosis/preview/solve`는 현재 학습진단 목록으로 이동합니다. 별도 5문항 UI 미리보기가 실행되는 것으로 안내하지 않습니다.

## 인증·모의 모드·AI 상태

모든 서버 프로필에 CSRF를 사용하고 프론트가 `/api/auth/csrf` 토큰을 자동 전달합니다. `VITE_PRODUCTION_CSRF`를 추가로 설정할 필요가 없습니다. 가입 시 대학·닉네임·학교 이메일을 입력하고 인증 완료 후 다시 로그인합니다.

`VITE_USE_MOCK_API=true` 또는 생략 시 일부 기능은 브라우저 모의 저장소를 사용합니다. 이때 진단은 H2·루프백에 한해 별도 로컬 진단 세션을 사용하며 승인 키가 필요합니다. MySQL/prod의 익명 진단은 차단됩니다. 팀 통합 확인은 false로 진행합니다.

학습 근거 부족으로 추천이 없거나 상위 단계가 잠긴 것은 정상일 수 있습니다. AI 외부 호출 실패 시 답안은 보류하고 BKT에 반영하지 않습니다. 현재 API 429·크레딧 0으로 유료 채점 검증은 보류돼 있습니다. 이를 고정된 모의 정답으로 대체하지 않습니다.

## 검증과 종료

frontend 폴더에서:

```bash
npm run build
npm run lint
npm run check:learning
```

2026-12-05 최종 통합 때 위 검사가 통과했습니다. 종료는 서버 터미널의 Ctrl+C입니다. Windows에서 npm.ps1이 차단되면 `npm.cmd ci`, `npm.cmd run dev` 또는 Command Prompt를 사용합니다.

`OPENAI_API_KEY`, SMTP 비밀번호, 승인 검증 키, DB 비밀번호는 VITE_ 변수나 프론트 파일에 넣지 않습니다. 실제 `.env`, node_modules, dist는 Git에 올리지 않습니다.
