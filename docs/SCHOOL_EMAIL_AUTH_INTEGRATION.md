# 학교 이메일 인증·보안 통합 안내

2026-12-06 실행 안내 갱신 · 2026-12-05 상우 담당자 전달본과 기존 soohwan 스터디 프로젝트 통합

처음 실행하는 팀원은 [전체 파트 실행 가이드](LOCAL_DEVELOPMENT.md)를 먼저 따릅니다. 기본 8080/5173과 현재 수환님 PC의 18081/5174를 구분합니다. 실제 학교 메일 수신→인증→로그인은 확인 완료이며, 개인 SMTP 설정은 다른 PC나 새 터미널에 자동 공유되지 않습니다. AI 검증 키·OpenAI API 키는 SMTP 앱 비밀번호와 별개입니다.

## 반영 범위

기존 API 경로, 프로필 8개 필드, 회원·게시글·신청·채팅·진단 저장, 그린 AuthLayout을 유지했습니다. 신규 가입에는 `university`(KNUT / KONKUK_GLOCAL)와 `nickname`(2~20자)이 추가됩니다. 기존 이메일·비밀번호만 보내던 가입 요청은 함께 수정해야 합니다.

- KNUT: `ut.ac.kr`, `a.ut.ac.kr` / KONKUK_GLOCAL: `kku.ac.kr`
- 학교 선택과 도메인 일치, 이메일 공백 제거·소문자 정규화, 비밀번호 UTF-8 72바이트 제한
- 6자리 인증 코드, 5분 유효, 재전송 60초 간격, 오입력 최대 5회
- 로그인 IP당 10회/분, 가입 IP당 10회/10분. 서버 메모리에 저장하며 재시작·다중 서버 간 공유되지 않습니다.
- 코드 해시 저장, 사용자→인증 레코드 잠금, 실패 횟수 커밋, 메일 발송 실패 시 가입 데이터 롤백
- 가입 후 PENDING_USER_ID만 저장. 인증 완료 후 다시 로그인해야 LOGIN_USER_ID가 생깁니다.
- SessionUsers에서 DB 인증 여부 검사. 기존 보호 API와 prod 전역 정책에서 미인증 접근 차단
- 모든 실행 프로필에 CSRF 적용. `/api/auth/csrf`는 한 곳에서만 제공하고 프론트의 ApiError·세션 확인·로그아웃 계약을 유지
- 운영 환경은 Secure·HttpOnly·SameSite=Lax 세션 쿠키 사용, 콘솔 인증 코드 발송 금지

학교 이메일 소유 확인이며 재학·캠퍼스 소속을 별도로 증명하는 기능은 아닙니다.

## MySQL 변경

`005-school-email-auth.sql`이 users에 nullable `email_verified_at`, `nickname`, `verified_school`을 추가하고 `email_verifications` 테이블을 만듭니다. 기존 테이블·레코드는 삭제하지 않습니다. 기존 회원에게 인증 완료를 자동 부여하지 않습니다.

Docker 도우미 사용 환경에서는 DB 백업 후 저장소 루트에서 실행합니다.

```bash
python3 backend/scripts/local_mysql.py migrate
```

이력·컬럼 형태를 확인하므로 정상 적용된 파일을 반복 실행하지 않습니다. 직접 구성한 DB에서는 기존 000·001·002·004 적용 후 005를 한 번 적용합니다. 이미 사용 중인 DB에 000을 재적용하지 않습니다. 앱은 `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`로 실행합니다.

## 로컬 인증 시험 - 실제 메일 발송 없음

```bash
python3 backend/scripts/local_mysql.py setup
python3 backend/scripts/local_mysql.py run-backend --auth-mode local
```

`local` 프로필에서는 콘솔에만 코드를 표시합니다. 가입에 입력한 학교 이메일 옆의 가장 최근 코드를 백엔드 터미널에서 확인하고 인증 화면에 입력합니다. 운영에서는 이 프로필을 사용하지 않습니다. 발송 모드가 없으면 서버는 실행되지만 가입·재전송은 503으로 실패하며 인증 완료를 흉내 내지 않습니다.

현재 수환님 PC의 새 인증 서버는 기존 실행 서버와 구분하기 위해 다음 포트로 실행했습니다.

```bash
python3 backend/scripts/local_mysql.py run-backend --auth-mode local --run-port 18081
```

프론트 `.env`는 `VITE_USE_MOCK_API=false`, `VITE_API_BASE_URL=`로 두고 프록시를 사용합니다. 현재 확인 화면은 5174이며, 다른 프론트 터미널에서 다음처럼 실행합니다.

```bash
cd frontend
VITE_API_BASE_URL='' CAPSTONE_API_PROXY_TARGET=http://localhost:18081 npm run dev -- --host 127.0.0.1 --port 5174
```

Windows에서는 `python3` 대신 `py -3`를 사용합니다. H2 임시 시험은 backend에서 `mvn spring-boot:run -Dspring-boot.run.profiles=local`을 사용합니다. H2는 재시작 시 데이터가 초기화됩니다.

## 실제 SMTP 메일 발송

발송 계정의 `MAIL_USERNAME`과 `MAIL_PASSWORD`를 백엔드를 실행하는 같은 터미널에 설정하고 실행합니다. Gmail은 일반 로그인 비밀번호 대신 Google에서 별도로 발급받은 **16자리 앱 비밀번호**를 사용합니다. 발급에는 Google 계정의 2단계 인증이 필요합니다. [Google 공식 안내](https://support.google.com/accounts/answer/185833?hl=ko)와 [앱 비밀번호 발급 페이지](https://myaccount.google.com/apppasswords)를 참고하세요.

`MAIL_USERNAME`은 앱 비밀번호를 발급한 발송용 Gmail 주소이고, 가입에 입력한 학교 이메일은 수신 주소입니다. 실제 비밀번호는 Git·프론트 .env에 저장하지 않습니다. 백엔드가 실행 중이면 먼저 Ctrl+C로 종료합니다.

Mac 기본 zsh 터미널에서는 저장소 루트에서 다음 명령어를 한 단계씩 실행합니다. 각 `read` 명령어 뒤의 입력 안내가 나오면 실제 값을 입력하고 Enter를 누릅니다. 비밀번호는 입력 중 화면에 보이지 않습니다.

```bash
read -r 'MAIL_USERNAME?발송용 Gmail 주소: '
read -r -s 'MAIL_PASSWORD?Gmail 앱 비밀번호: '; echo
export MAIL_USERNAME
export MAIL_PASSWORD="${MAIL_PASSWORD//[[:space:]]/}"
python3 backend/scripts/check_smtp.py --authenticate
```

`SMTP 인증 성공`이 표시되면 **같은 터미널**에서 실행합니다. 현재 프론트 프록시의 대상인 18081 포트를 사용합니다.

```bash
python3 backend/scripts/local_mysql.py run-backend --auth-mode smtp --run-port 18081
```

Linux Bash에서는 주소 입력에 `read -r -p '발송용 Gmail 주소: ' MAIL_USERNAME`, 비밀번호 입력에 `read -r -s -p 'Gmail 앱 비밀번호: ' MAIL_PASSWORD; echo`를 사용하고 이후 export·점검·실행 명령은 위와 동일하게 실행합니다.

PowerShell:

```powershell
$env:MAIL_USERNAME = '<발송용 Gmail 주소>'
$mailSecret = Read-Host 'Gmail app password' -AsSecureString
$env:MAIL_PASSWORD = ([System.Net.NetworkCredential]::new('', $mailSecret).Password) -replace '\s', ''
py -3 backend/scripts/check_smtp.py --authenticate
# 인증 성공 확인 후 같은 터미널에서 실행
py -3 backend/scripts/local_mysql.py run-backend --auth-mode smtp --run-port 18081
```

`check_smtp.py`는 환경변수 존재 여부·이메일 형식·비밀번호 16자리·공백 여부를 점검합니다. `--authenticate`를 붙이면 TLS 연결 후 Google 로그인만 검사하며 메일은 보내지 않습니다. 주소·비밀번호 값과 원문 SMTP 응답은 출력하지 않고, 실패 시 오류 종류와 숫자 응답 코드만 표시합니다. 형식 검사 통과만으로 계정과 비밀번호가 일치한다고 보장하지 않습니다.

`MailAuthenticationException`이 발생하면 앱 비밀번호를 발급한 계정과 `MAIL_USERNAME`이 같은지, 일반 로그인 비밀번호를 입력하지 않았는지, 설정과 실행을 같은 터미널에서 했는지 확인하고 점검 도구를 실행합니다. 점검 결과만 공유하고 비밀번호는 공유하지 않습니다.

로컬 콘솔과 SMTP가 함께 켜져도 SMTP만 사용합니다. SMTP는 STARTTLS 필수·서버 인증서 확인·연결/읽기/쓰기 시간 제한을 사용합니다. 서버 시작 후 웹에서 인증번호 재전송 → 학교 메일 수신 → 가장 최근 코드로 인증 → 로그인 순서로 확인합니다. 재전송은 60초 간격이며 코드는 5분 이내에 입력합니다.

prod 실행은 기존 MySQL 설정을 유지한 채 `mysql,smtp,prod` 프로필을 사용하고 HTTPS·허용 Origin을 준비합니다. 허용 Origin 설정 이름은 기존 `security.allowed-origin`을 유지합니다. 기존 DB 환경변수 `CAPSTONE_DB_*`와 TLS 설정을 참고본의 DB_URL/DB_USERNAME 방식으로 바꾸지 않았습니다.

## 프론트 확인 순서

1. 대학·학교 이메일·닉네임·비밀번호를 입력해 가입합니다.
2. 인증 화면에서 받은 숫자 6자리를 입력합니다. 코드는 5분 유효하며 재전송은 60초 제한입니다.
3. 인증 완료 후 로그인 화면으로 이동합니다. 가입한 이메일·비밀번호로 로그인합니다.
4. 프로필·모집글·신청·문의·진단·추천 화면을 확인합니다. 미인증 로그인은 인증 화면으로 안내됩니다.
5. 로그아웃 후 보호 API 접근이 차단되는지 확인합니다.

## 기존 계정과 모의 추천 데이터

기존 회원·모집글·참가 신청·채팅·학습 기록은 유지됩니다. 다만 기존 회원은 이메일 인증 완료 값이 없으므로 재인증 전 로그인할 수 없습니다. 기존 학교 이메일 계정은 올바른 비밀번호로 로그인해 인증 대기 상태로 진입한 뒤 재전송·인증합니다.

기존 일반 이메일 및 `example.invalid` 모의 계정은 실제 학교 이메일로 인증할 수 없습니다. 자동으로 인증 완료 처리하거나 학교 계정으로 바꾸지 않았습니다. 실사용 계정의 이메일 변경·소유권 확인·데이터 이전은 별도 협의가 필요합니다.

추천 테스트 JSON과 10개 모집글·구성원·합성 학습 상태는 유지합니다. 기존 공개 모의 계정을 이용하던 `--verify-api`의 로그인은 새 정책에 따라 차단됩니다. JSON은 순수 추천 계산 테스트 입력으로 사용할 수 있으며, 실제 서비스 검증에는 학교 인증 계정과 해당 계정의 진단 기록을 사용합니다. 예전 PDF/전달 ZIP은 인증 통합 전 기준입니다.

## 검증과 남은 확인

오프라인 테스트는 메일 발송을 메모리 캡처로 대체하며 실제 SMTP·유료 AI를 호출하지 않습니다. 승인 문항 관련 테스트에는 AI 담당자가 제공한 AI_APPROVAL_HMAC_KEY를 테스트 프로세스에 전달해야 합니다.

- 가입·학교 불일치·닉네임/비밀번호 경계값·이메일 정규화
- 인증 만료·오입력 5회·재전송 제한·발송 실패 시 가입 롤백
- 인증 대기 접근 차단·인증 후 재로그인·로그아웃·CSRF 누락 거부
- 기존 스터디·참여·채팅·추천·진단 회귀 테스트, prod 설정 테스트
- MySQL 마이그레이션 반복 실행과 기존 레코드 보존, 실제 HTTP 쿠키·CSRF 흐름

공개 배포 환경의 HTTPS·Origin·프록시별 요청 제한 정책과 두 학교의 모든 허용 도메인별 수신 여부는 별도 확인 대상입니다.


## 2026-12-05 검증 결과

- 백엔드 전체 57개 테스트가 H2와 새 MySQL 8.4.8 전용 스키마에서 각각 통과했습니다.
- 프론트 build·lint·check:learning이 통과했습니다.
- 실제 로컬 HTTP에서 CSRF 누락 거부, 가입, 미인증 접근 차단, 콘솔 코드 인증, 로그인, 프로필 8개 필드, 모집글·채팅·진단 접근, 로그아웃을 확인했습니다.
- 005 적용 전 기존 20개 업무 테이블의 기존 컬럼 데이터 해시를 기록하고 적용 후 일치함을 확인했습니다. 적용 이력 테이블은 새 이력만 추가됐습니다.
- 기존 계정의 email_verified_at은 모두 NULL로 유지했습니다. 이후 로컬 확인용 신규 학교 계정 하나를 별도로 가입·인증했습니다.
- 기존 공유 코드 원본은 `/Users/kimsoohwan/Downloads/sangwoo-auth-only/`이며 변경하지 않았습니다. 전달본 기준 원본 커밋은 `4a0aac208d531761cda4534a2e727a589f8bd8fc`입니다.
- SMTP 점검 도구에서 Google 인증 성공 후 백엔드를 SMTP 모드로 실행했습니다. 이후 수환님이 실제 학교 이메일로 인증번호 수신 → 인증 완료 → 로그인을 확인했습니다. 해당 결과는 사용자 확인 기록이며 자동화 테스트의 메일 발송 대체 결과와 구분합니다.
- SMTP 점검 도구는 설정 누락·예시 주소·공백·정상 형식·인증 성공·인증 거부·연결 실패의 7가지 경우를 모의 연결로 검증했습니다. 주소·비밀번호 미출력과 메일 미발송을 확인했습니다.
- 실제 유료 AI 호출은 수행하지 않았습니다.

## 현재 통합 이후 확인 범위

인증 단독 통합 시점의 57개 검증 기록은 위에 보존했습니다. 최신 AI까지 통합한 `048d0bf`에서는 H2/MySQL 백엔드 테스트가 각각 61개 통과했습니다. 학교 인증·CSRF를 유지하고 MySQL/prod의 익명 진단 우회를 차단했습니다. 전체 파트 실행·종료·오류 조치는 [공통 실행 가이드](LOCAL_DEVELOPMENT.md)를 따릅니다.
