# 충주시 대학 간 AI 학습진단 기반 스터디 매칭 플랫폼

건국대학교 글로컬캠퍼스와 한국교통대학교 충주캠퍼스 학생들이 공통 학습 주제·목표·일정이 맞는 소규모 오프라인 스터디를 찾고 참여하는 서비스입니다. 기존 팀빌딩 코드와 API를 재사용하여 저장소 이름은 `team_builder`를 유지합니다.

2026-12-06 갱신 · 통합 코드 기준 `048d0bf` (`soohwan`). [전체 파트 실행 가이드](docs/LOCAL_DEVELOPMENT.md)에서 처음 설치부터 종료까지 확인하세요. 문서 갱신 시점에는 최종 통합 코드를 `soohwan`에 push했으며, main 병합 여부는 별도로 확인합니다.

## 최종 발표 PPT

[최종 발표 보러가기](https://view.officeapps.live.com/op/view.aspx?src=https%3A%2F%2Fraw.githubusercontent.com%2Fdchan1898%2Fteam_builder%2Fmain%2Fdocs%2F%25EC%25BA%25A1%25EC%258A%25A4%25ED%2586%25A4_A%25ED%258C%2580_%25ED%2594%2584%25EB%25A1%259C%25EC%25A0%259D%25ED%258A%25B8_%25EB%25B0%259C%25ED%2591%259C%25EC%259E%2590%25EB%25A3%258C%25281%2529.pptx)

## 먼저 읽을 문서

| 담당/목적 | 실행 문서 |
|---|---|
| 처음 실행하는 팀원·전체 시연 | [전체 파트 실행 가이드](docs/LOCAL_DEVELOPMENT.md) |
| 프론트엔드 | [화면 실행·저장 반영·프록시](frontend/README.md) |
| 백엔드 | [서버 실행·API·검증](backend/README.md) |
| 데이터 | [MySQL 구성·기존 DB 갱신·검증](docs/DATABASE_SETUP.md) |
| 인증·보안 | [학교 이메일 인증·SMTP 설정](docs/SCHOOL_EMAIL_AUTH_INTEGRATION.md) |
| AI | [문항·BKT 모듈 실행](AI/README.md), [실제 채점 API 설정](docs/AI_GRADING_INTEGRATION.md) |
| 통합·보고서 | [최종 통합과 검증 기록](docs/AI_FINAL_INTEGRATION_2026-12-05.md) |

## 현재 구현과 확인 범위

| 기능 | 상태 |
|---|---|
| 학교 이메일 가입·인증·로그인·로그아웃 | 학교 선택·닉네임·도메인 제한·실제 SMTP·인증 대기 처리 연결. 학교 메일 수신→인증→로그인은 사용자 확인 완료 |
| 프로필 | 기존 8개 필드 조회·수정 및 공통 그린 디자인 유지 |
| 스터디·참여 | 작성·검색·목록·상세, 신청·수락·거절·취소, 정원·일정 중복 검사 연결 |
| 모집자 1:1 문의 | 방 생성·목록·텍스트 송수신·이력·권한 검사. 약 3초 간격 조회 |
| 학습진단 | 실제 승인 문항 출제·답안·재채점·결과·이력 API와 화면 연결. 승인 문항 검증 키 필요 |
| BKT·추천 | 4단계 학습 상태, 수준·멘토·주제 추천과 이유, 해금 단계 기준 선택·참가 가능/정원 필터 연결 |
| 서술형 AI 채점 | OpenAI Responses API 연결. 키·모델·AI 활성화·사용 가능한 API 크레딧 필요. 현재 실제 호출은 HTTP 429로 보류됐고 크레딧 잔액 0을 확인하여 유료 채점 검증을 중단한 상태 |
| 데이터 유지 | MySQL 8.4.8, Docker 실행 도우미, 000~005 스키마 파일 통합. 기본 H2는 재시작 시 초기화 |
| 보안 | BCrypt·세션·이메일 인증 확인, 모든 프로필의 CSRF, 요청 횟수 제한. prod의 Secure 쿠키·전역 API 접근 검사 |

진단·추천·자동 멘토 역할 계산은 **파이썬 기초**를 지원합니다. 추천은 실측 학습 근거가 부족하면 `UNAVAILABLE`을 반환합니다. 일반 학습에서는 멘토 후보를 제안하고, 멘토·멘티 방식에서는 충분한 근거와 유일한 최고 후보가 있을 때 역할을 지정합니다.

별도 모임 진행·완료 및 사후 진단 화면, 운영 배포와 전체 사용자 흐름 검증은 남아 있습니다. 프로필 공개 여부는 문자열 저장까지 구현했습니다. 관리자·첨부파일·게시글 삭제는 범위에서 제외했고 타이머·그룹 경쟁은 구현하지 않았습니다. 학교 이메일 인증은 이메일 소유 확인이며 재학·캠퍼스 소속을 별도로 보증하지 않습니다.

## 빠른 실행: 기본 기능부터 확인

준비: Git, **JDK 17**, Maven 3.x, **Node.js 22.13 이상인 22.x**, npm. MySQL 사용 시 Docker Desktop과 Python 3도 설치합니다. AI Python 도구는 Python 3.12를 권장합니다.

VS Code에서 `team_builder` 전체 폴더를 열고 터미널 두 개를 만듭니다. 아래 명령은 각 터미널이 저장소 루트에서 시작한다고 가정합니다. 기본 기능 실행에는 OpenAI 키·크레딧이 필요하지 않습니다.

터미널 1: Docker Desktop을 켠 뒤 MySQL과 백엔드를 실행합니다.

```bash
python3 backend/scripts/local_mysql.py setup
python3 backend/scripts/local_mysql.py run-backend --auth-mode local
```

처음에는 MySQL 3306, 백엔드 8080이 기본입니다. `setup`은 기존 설정을 유지하므로 재실행 시 저장된 포트를 사용합니다. 가입 후 **local 모드의 인증번호는 백엔드 터미널**에서 확인합니다. 실제 이메일 발송은 [SMTP 설정](docs/SCHOOL_EMAIL_AUTH_INTEGRATION.md)을 사용합니다.

터미널 2: 프론트를 실행합니다.

```bash
cd frontend
```

처음에만 `.env.example`을 `.env`로 복사하고 아래 두 값을 맞춥니다. 기존 `.env`는 덮어쓰지 말고 필요한 값만 수정하세요.

```dotenv
VITE_USE_MOCK_API=false
VITE_API_BASE_URL=
```

```bash
npm ci
npm run dev
```

[http://localhost:5173/main](http://localhost:5173/main)을 엽니다. 빈 API 주소는 Vite 프록시를 통해 백엔드 8080에 연결합니다. 백엔드가 다른 포트라면 [포트 변경 방법](docs/LOCAL_DEVELOPMENT.md#현재-수환님-pc-또는-다른-포트)을 따르세요. 실제 연결 확인에는 `npm run dev`를 사용합니다.

Docker 없이 임시 확인하려면 저장소 루트의 별도 터미널에서 다음을 실행합니다. 기존 MySQL/prod 환경변수가 없는 터미널을 사용합니다.

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

H2 데이터는 서버 재시작 시 삭제됩니다. MySQL은 볼륨에 데이터가 남고 서버 세션은 재시작 시 사라집니다. 팀원별 로컬 DB는 서로 공유되지 않습니다. 프론트·백엔드는 각각 Ctrl+C로 종료하고, DB도 중지하려면 루트에서 `python3 backend/scripts/local_mysql.py stop`을 실행합니다.

## 현재 PC의 실제 실행

수환님 PC는 MySQL **3307**, SMTP 백엔드 **18081**, 프론트 **5174**입니다. SMTP 환경변수를 입력한 터미널에서 백엔드를 시작합니다.

```bash
python3 backend/scripts/local_mysql.py run-backend --auth-mode smtp --run-port 18081
```

다른 터미널에서:

```bash
cd frontend
VITE_API_BASE_URL='' CAPSTONE_API_PROXY_TARGET=http://localhost:18081 npm run dev -- --host 127.0.0.1 --port 5174
```

[http://localhost:5174/main](http://localhost:5174/main)을 엽니다. Windows 명령과 SMTP·승인 키·OpenAI 설정은 [전체 실행 가이드](docs/LOCAL_DEVELOPMENT.md)에 있습니다. 수환님 PC에 저장한 개인 키·DB 설정은 Git에 없으므로 팀원은 자신의 설정을 준비해야 합니다.

## 검증

2026-12-05 최종 통합 코드에서 다음을 통과했습니다. 문서 갱신 작업에서 같은 전체 테스트를 다시 실행한 결과는 아닙니다.

| 대상 | 결과 |
|---|---|
| 백엔드 | H2·새 MySQL 검증 스키마에서 각각 61개 |
| AI 계산 | Java 71개·Python 63개 |
| 실행 도우미 | 환경변수 전달 2개 |
| 프론트 | build·lint·check:learning |

외부 AI 판정은 모의 응답으로 검증했습니다. 실제 유료 채점 성공·정확도·비용·지연 평가를 완료했다고 해석하지 않습니다. 승인 문항은 200개이며 2026-12-05 로컬 설정 점검에서 전체 서명을 확인했습니다.

기본 재검증은 승인 키를 설정한 새 터미널의 `backend`에서 `mvn test`, `frontend`에서 `npm run build`, `npm run lint`, `npm run check:learning`을 실행합니다. MySQL 테스트는 실사용 DB가 아닌 매번 새 전용 검증 스키마를 사용합니다.

## API·설계·기록

- [스터디 참여 API](docs/STUDY_PARTICIPATION_API.md), [채팅 API와 연결 기록](docs/LEARNING_AND_CHAT_INTEGRATION.md)
- [학습 API 계약](AI/specs/integration-contract.json), [추천 정책](docs/AI_RECOMMENDATION_SPEC_2026-11-23.md)
- [진단 저장 구조](docs/LEARNING_PERSISTENCE.md), [AI 채점·BKT 저장](docs/AI_DIAGNOSIS_PERSISTENCE.md)
- [추천 합성 데이터](docs/AI_RECOMMENDATION_TEST_DATA.md)
- [과거 문제풀이 UI 제작 기록](docs/ASSESSMENT_UI_PROGRESS_2026-11-25.md)

날짜가 있는 변경 기록은 당시 상태를 보존합니다. 현재 실행 방법은 이 README와 전체 실행 가이드를 기준으로 확인합니다. 소스·테스트·마이그레이션·예시 환경설정은 공유하고, 실제 `.env`·키·비밀번호·DB·로그·빌드 산출물은 커밋하지 않습니다.
