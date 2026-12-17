# 스터디 모집 플랫폼 백엔드

충주시 대학 간 스터디 플랫폼의 회원·프로필·게시글·참여 API입니다.
Java 17, Spring Boot 3.3.6, Spring Data JPA와 Spring Security를 사용합니다. 기본 DB는 H2 메모리 DB입니다.

[학교 이메일 인증 실행·기존 계정 안내](../docs/SCHOOL_EMAIL_AUTH_INTEGRATION.md)를 참고하세요. 005 적용 및 local 또는 smtp 발송 모드가 필요합니다.

## 실행과 검증

2026-12-06 · 통합 코드 `048d0bf` 기준. 처음 실행하는 팀원은 [전체 실행 가이드](../docs/LOCAL_DEVELOPMENT.md), DB 담당자는 [MySQL 구성 안내](../docs/DATABASE_SETUP.md)를 따릅니다. 백엔드는 AI Java 소스를 함께 빌드하므로 저장소 전체가 필요합니다. 별도 Python AI 서버는 실행하지 않습니다.

JDK 17·Maven 3.x를 준비하고 저장소 루트에서 Docker Desktop을 켠 뒤 실행합니다.

```bash
python3 backend/scripts/local_mysql.py setup
python3 backend/scripts/local_mysql.py run-backend --auth-mode local
```

도우미는 MySQL 8.4.8·전용 계정·TLS 연결·스키마 validate를 준비합니다. 기본 DB/백엔드 포트는 3306/8080이며 기존 개인 설정이 있으면 유지합니다. 데이터·비밀번호를 Git 밖의 개인 파일과 Docker 볼륨에 보관합니다. local 모드의 인증 코드는 터미널에만 표시합니다.

현재 수환님 PC는 MySQL 3307, 실제 메일 서버 18081입니다. [SMTP 환경변수](../docs/SCHOOL_EMAIL_AUTH_INTEGRATION.md)를 설정한 같은 터미널에서:

```bash
python3 backend/scripts/local_mysql.py run-backend --auth-mode smtp --run-port 18081
```

프론트의 API 대상도 18081로 맞추며 [프론트 README](../frontend/README.md)의 프록시 명령을 사용합니다. `Started BackendApplication`은 요청을 기다리는 정상 실행 상태입니다. 백엔드 재시작 후 다시 로그인합니다.

Docker 없이 H2로 임시 실행하려면 MySQL/prod 환경변수가 없는 새 터미널에서:

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

H2는 재시작 시 데이터가 삭제됩니다. `local`/`smtp` 없이 실행하면 가입·재전송은 메일 발송 설정 503으로 실패합니다. 실제 문항 진단에는 H2에서도 승인 검증 키가 필요합니다.

### 기존 MySQL 갱신

기존 DB를 백업하고 백엔드를 종료한 후 루트에서 실행합니다.

```bash
python3 backend/scripts/local_mysql.py migrate
```

기본 000·001·002와 로컬 이력이 준비된 DB를 전제로, 004 selection_seed와 005 학교 인증 스키마를 검사합니다. 이미 적용한 파일은 변경·재실행하지 않습니다. 직접 설치한 MySQL은 새 빈 DB에 000→001→002→004→005를 적용하고 환경변수·TLS·mysql 프로필·validate를 직접 설정합니다. 003은 도우미용 이력입니다. 상세 절차는 [데이터 안내](../docs/DATABASE_SETUP.md)를 따릅니다.

### 테스트와 종료

승인 키를 설정한 별도 터미널의 backend 폴더에서 `mvn test`를 실행합니다. H2 검증에는 MySQL/prod 환경변수가 없어야 합니다. MySQL 검증은 매번 새 전용 테스트 DB를 사용합니다. 실사용 DB에 전체 테스트를 실행하지 않습니다. 테스트 메일·외부 AI 판정은 모의 처리하므로 실제 SMTP·OpenAI API 키가 필요하지 않습니다.

2026-12-05 기준 H2/MySQL 각각 61개 테스트가 통과했습니다. 루트의 `python3 -m unittest discover -s backend/scripts/tests -v`로 실행 환경 전달 2개 테스트를 확인할 수 있습니다.

백엔드는 Ctrl+C로 종료합니다. DB도 중지하려면 루트에서 `python3 backend/scripts/local_mysql.py stop`을 실행합니다. Docker 볼륨을 지우지 않으면 데이터가 유지됩니다.

## 현재 API

| 메서드 | 경로 | 기능 |
|---|---|---|
| GET | `/api/auth/csrf` | 변경 요청용 CSRF 토큰 |
| POST | `/api/auth/email/verify` | 인증 대기 세션의 코드 확인 |
| POST | `/api/auth/email/resend` | 인증 코드 재전송 |
| POST | `/api/auth/signup` | 회원가입 |
| POST | `/api/auth/login` | 로그인 |
| POST | `/api/auth/logout` | 세션 종료 |
| GET / PUT | `/api/profile/me` | 본인 프로필 조회·수정 |
| GET / POST | `/api/posts` | 게시글 목록·작성 |
| GET | `/api/posts/{id}` | 게시글 상세 |
| POST | `/api/posts/{id}/applications` | 참가 신청 |
| GET | `/api/posts/{id}/applications` | 개설자 전용 신청 목록 |
| PATCH | `/api/applications/{id}` | 수락·거절·취소 |
| GET | `/api/applications/me` | 본인 신청 이력 |
| GET | `/api/study-groups/me` | 본인 개설·참여 확정 스터디 |
| POST | `/api/posts/{postId}/chat-room` | 모집글 작성자와 1:1 문의방 생성/조회 |
| GET | `/api/chat-rooms` | 본인 문의방 목록 |
| GET | `/api/chat-rooms/{id}` | 본인 문의방 상세 |
| GET | `/api/chat-rooms/{id}/messages?afterId=0` | 문의방 메시지 이력 |
| POST | `/api/chat-rooms/{id}/messages` | 메시지 전송·중복 방지 |
| GET | `/api/recommendations/me?stage=BASIC` | 해금 단계 기준 수준·멘토·주제 추천. stage 생략 시 최종 해금 단계. 학습 근거 부족 시 UNAVAILABLE |
| GET | `/api/diagnoses/catalog` | 단계별 응시 자격·진행 회차 |
| POST | `/api/diagnoses` | 실제 진단 시작 |
| POST | `/api/diagnoses/{roundId}/next` | 다음 문항 출제 |
| POST | `/api/diagnoses/{roundId}/items/{itemId}/answer` | 답안 제출·채점·저장 |
| POST | `/api/diagnoses/{roundId}/items/{itemId}/retry` | 미확정 답안 재채점 |
| POST | `/api/diagnoses/{roundId}/finish` | 회차 종료·결과 저장 |
| GET | `/api/diagnoses/me` | 본인 진단 이력 |
| GET | `/api/diagnoses/{roundId}/result` | 본인 진단 결과 |
| POST | `/api/grading/short-answer` | 승인 서술형 6단계 채점 (기본 비활성화·로그인 필요) |

기존 게시글 API 경로와 `title`, `contents`를 유지합니다. 스터디 작성에는 주제·태그·목표·일정·장소·정원을 추가합니다.
일정이 추후 협의이면 `startAt`, `endAt`을 모두 `null`로 전송합니다. 한쪽만 생략할 수 없으며, 직접 지정하는 일정은 미래의 시작 시각과 그 이후의 종료 시각이어야 합니다. 장소가 추후 협의이면 기존 `location` 필드에 `"추후 협의"`를 전송합니다. 두 선택은 서로 독립적이며 DB 컬럼 추가는 없습니다.
일정 미정 모임도 정원 내 참가 신청·수락·취소와 모집 전 1:1 문의를 지원합니다. 진단 근거가 있는 파이썬 모임은 추천 후보에도 포함됩니다. 일정 중복 검사는 시각이 정해진 모임끼리 적용하므로, 미정 일정은 참여자끼리 확인해야 합니다. 현재 모집글 일정·장소를 나중에 수정하는 API는 별도 구현되어 있지 않습니다.
필드·응답·상태·권한·잠금 규칙은 [스터디 참여 API](../docs/STUDY_PARTICIPATION_API.md)를 기준으로 확인하세요.
실제 진단 시작·출제·답안 제출·재채점·종료·이력·결과 API를 통합했습니다. 실제 문항 응시는 승인 문항과 검증 키가 필요합니다. 모임 완료 API는 아직 없습니다. 서술형 6단계 채점 API는 기본 비활성화 상태로 별도 추가했습니다.

1대1 채팅방·메시지 API는 구현했습니다. [채팅 계약과 권한](../docs/LEARNING_AND_CHAT_INTEGRATION.md)을 참고하세요.

## 외부 AI 서술형 채점

외부 AI 채점은 기본적으로 비활성화되어 있습니다. 로그인이 필요하며, 서버 측
승인 기록이 유효한 문항만 `questionId`와 `answer`로 채점합니다.
1~3단계 로컬 검사 후 4~5단계에 OpenAI Responses API를 호출하고,
모든 조건을 만족해야 정답으로 확정합니다. 모델 호출 실패는 `NEEDS_REVIEW`입니다.
사용자 답안으로 승인/채점 기준을 덮어쓰지 않습니다.

실행 환경변수는 `AI_APPROVAL_HMAC_KEY`, `AI_GRADING_APPROVED_DIR`, `AI_GRADING_ENABLED`, `OPENAI_API_KEY`, `AI_GRADING_MODEL`입니다. 도우미는 명시한 AI 환경변수를 개인 파일보다 우선합니다. 현재 실제 유료 호출은 HTTP 429·크레딧 0 확인 후 보류했습니다. 상세 입력 순서와 장애 조치는 [공통 AI 실행 절차](../docs/LOCAL_DEVELOPMENT.md#7-ai-파트-실제-진단과-외부-채점), [AI 채점 통합 명세](../docs/AI_GRADING_INTEGRATION.md)를 참고하세요.

## 프로필

기존 8개 필드를 모두 문자열로 처리합니다.

```json
{
  "name": "이름",
  "university": "대학교",
  "major": "전공",
  "desiredRole": "함께 풀이를 설명하고 싶어요",
  "techStack": "파이썬 기초",
  "introduction": "자기소개",
  "availability": "토요일 오후",
  "profileVisibility": "공개"
}
```

`introduction`은 최대 1000자, 나머지는 최대 255자입니다. 누락·null은 허용하지 않으며 빈 문자열은 허용합니다.
`university`는 자유 입력이므로 인증된 학교 소속을 의미하지 않습니다.
`desiredRole`은 자유 소개이며 자동 역할 선호 enum이 아닙니다.
`profileVisibility`는 현재 문자열 저장만 구현됐으며 검색 공개 제어는 미구현입니다.

## 참여 상태와 일관성

신청 상태는 `PENDING`, `ACCEPTED`, `REJECTED`, `CANCELLED`입니다.
개설자 포함 2~4명 정원을 적용하고, 수락·취소 후 확정 인원을 재계산합니다.
사용자와 모임 행의 잠금 및 트랜잭션으로 정원 초과·같은 시간 중복 확정을 차단합니다.
신청·수락·취소 정책과 H2 검증 범위는 상세 API 문서를 참고하세요.

## 오류

기존 `{ "message": "안내" }` 형식입니다.
400 입력 오류, 401 미로그인·로그인 실패, 403 인증/권한·CSRF, 404 없음, 409 중복·정원·일정·상태 충돌, 429 가입/로그인/인증 요청 제한, 503 메일·AI·문항 설정 오류를 사용합니다. 외부 OpenAI 429는 백엔드의 인증 요청 제한과 구분하며 현재 채점 흐름에서는 보류 결과로 저장될 수 있습니다.
첨부 업로드·게시글 삭제·관리자 모드 API는 제공하지 않습니다.

## 미구현과 개발 설정

- 실제 학교 SMTP 수신·인증·로그인은 확인 완료. 두 학교의 모든 도메인과 운영 환경 검증은 별도
- 개인 환경의 승인 검증 키·유료 AI 설정과 실제 사용 흐름 최종 검증
- 운영용 DB 마이그레이션 자동화와 공개 배포 설정
- 별도 모임 동의·진행·완료 상태

컨트롤러의 공통 세션 검증에서 이메일 인증 완료도 확인합니다. 모든 프로필에서 CSRF 보호를 사용합니다.
`prod`에는 전역 API 세션 접근 검사와 Secure 쿠키가 추가됩니다. CSRF 보호는 모든 프로필에서 사용합니다. 실제 공개 배포 검증은 별도입니다.

## 코드 구조

- `auth`: 회원가입·로그인·로그아웃
- `user`: 계정·프로필
- `post`: 일반 게시글·구조화 스터디 저장·조회
- `study`: 신청·수락·거절·취소·일정과 정원 검사
- `chat`: 모집글별 1대1 문의방·메시지·권한·커서 조회
- `common`: 세션 사용자 확인·오류 응답
- `config`: 개발용 Security·CORS·비밀번호 인코더
- `grading`: 승인 문항 게이트·6단계 서술형 채점·외부 Responses API 연동(기본 비활성화)
- `learning`: 진단 회차·출제·응답·채점 시도·단계별 BKT 저장
- `recommendation`: 실제 학습 상태 기반 수준·멘토·주제 추천
- `scripts/local_mysql.py`: 비밀번호를 Git 밖에 보관하는 로컬 DB 실행 도우미
- `src/test`: API·참여·채팅·추천·채점·진단 저장·보안 회귀 테스트
