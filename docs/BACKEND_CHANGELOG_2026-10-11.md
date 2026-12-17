# 프론트 변경사항 반영 및 백엔드 연결 작업 보고서

이 문서는 2026년 10월 11일 작업 당시의 기록입니다. 현재 API는 STUDY_PARTICIPATION_API.md를 참고하세요.

작성일: 2026년 10월 11일 (한국 시간)
프로젝트: team_builder
대상 경로: `/Users/kimsoohwan/capstone/team_builder`
기준: 프론트 담당자의 변경사항 전달 목록과 현재 로컬 코드

## 1. 작업 목적과 범위

최신 프론트의 요청·응답 형식에 맞춰 백엔드 프로필을 확장하고, 프론트에서 삭제한 기능의 백엔드 코드를 정리했습니다. 기존 회원가입·로그인·프로필·게시글 연결을 유지하며 관리자 기능은 제외했습니다.

이번 작업은 백엔드 코드, 테스트, API 및 실행 문서에 반영했습니다. 이메일 인증이나 검색 기능은 새로 구현하지 않았습니다.

## 2. 변경사항

| 구분 | 이전 상태 | 반영 결과 |
|---|---|---|
| 프로필 | name, major, techStack, introduction 4개 필드 | university, desiredRole, availability, profileVisibility 추가: 총 8개 |
| 게시글 작성 | JSON과 Multipart 모두 지원 | title, contents를 포함한 JSON만 지원 |
| 첨부파일 | 업로드·DB 저장·다운로드·URL 반환 | 관련 엔티티·저장소·API·응답 필드 제거 |
| 게시글 삭제 | 작성자 삭제 API 및 권한 확인 | API와 관련 처리 제거 |
| 관리자 | 앞선 작업에서 제거 | 제외 상태 유지 |
| 테스트·문서 | 첨부·삭제 기능 포함 | 최신 규격과 제거된 기능에 맞춰 갱신 |

### 프로필 처리

`Profile` 엔티티, `ProfileRequest`, `ProfileController`에 8개 필드를 반영했습니다. 회원가입 시 프로필의 모든 문자열은 빈 문자열로 초기화됩니다. 수정 요청은 전체 8개 필드를 전달하는 방식입니다.

| 필드 | 의미 | 형식 | 최대 길이 |
|---|---|---|---|
| name | 이름 | string | 255자 |
| university | 대학 | string | 255자 |
| major | 전공 | string | 255자 |
| desiredRole | 희망 역할 | string | 255자 |
| techStack | 기술스택 | string | 255자 |
| introduction | 자기소개 | string | 1000자 |
| availability | 활동 가능 조건 | string | 255자 |
| profileVisibility | 검색 공개 여부 | string | 255자 |

모든 필드는 null이나 누락을 허용하지 않으며 빈 문자열은 허용합니다. `profileVisibility`는 현재 프론트와 동일한 자유 입력 문자열입니다. 저장·조회만 구현했으며, 공개/비공개의 허용값과 실제 검색 노출 정책은 아직 확정되지 않았습니다.

### 제거한 코드

- `post/Attachment.java`, `post/AttachmentRepository.java`
- 게시글 Multipart 작성 및 첨부파일 저장 처리
- 첨부 다운로드 API와 `PostResponse.attachments`
- 게시글 DELETE API와 작성자 삭제 권한 처리
- `application.yml`의 업로드 용량 설정
- 업로드 용량 초과 전용 예외 처리
- 기존 첨부·삭제 성공 테스트

## 3. 현재 API 규격

API 기본 주소는 `http://localhost:8080`입니다. 프론트에서는 `http://localhost:5173/api/...`로 요청하며 Vite 프록시가 백엔드로 전달합니다. 로그인은 서버 세션·쿠키 방식입니다.

| 메서드 | 경로 | 기능 | 성공 상태 | 로그인 필요 |
|---|---|---|---|---|
| POST | /api/auth/signup | 회원가입 | 201 | 아니오 |
| POST | /api/auth/login | 로그인 | 200 | 아니오 |
| POST | /api/auth/logout | 로그아웃 | 204 | 아니오: 기존 세션이 있으면 종료 |
| GET | /api/profile/me | 내 프로필 조회 | 200 | 예 |
| PUT | /api/profile/me | 내 프로필 전체 수정 | 200 | 예 |
| GET | /api/posts | 게시글 목록 조회 | 200 | 예 |
| GET | /api/posts/{id} | 게시글 상세 조회 | 200 | 예 |
| POST | /api/posts | 게시글 작성 | 201 | 예 |

로그아웃 API는 유지하지만 현재 프론트에는 로그아웃 UI가 없습니다. 게시글 목록은 id 내림차순으로 반환합니다.

### 프로필 수정 요청과 조회 응답 예시

```json
{
  "name": "김수환",
  "university": "국립한국교통대학교",
  "major": "컴퓨터공학",
  "desiredRole": "백엔드",
  "techStack": "Java, Spring Boot",
  "introduction": "프로젝트 팀원을 모집합니다.",
  "availability": "평일 오후",
  "profileVisibility": "공개"
}
```

### 게시글 작성 요청

Content-Type: `application/json`

```json
{
  "title": "프로젝트 팀원 모집",
  "contents": "함께 개발할 팀원을 모집합니다."
}
```

제목은 공백만으로 구성할 수 없고 최대 200자입니다. 저장 시 제목 앞뒤 공백을 제거합니다. 내용은 문자열이며 최대 10000자이고 빈 문자열은 허용합니다.

### 게시글 응답 예시

```json
{
  "id": 1,
  "title": "프로젝트 팀원 모집",
  "contents": "함께 개발할 팀원을 모집합니다.",
  "author": "user@example.com",
  "date": "2026-10-11"
}
```

첨부파일이나 다운로드 URL 필드는 반환하지 않습니다.

## 4. 검증 결과

2026년 10월 11일 `mvn clean test`로 제거된 클래스까지 정리한 뒤 검증했습니다. 추가 입력 검증 테스트 반영 후 `mvn test`도 통과했습니다. 최종 결과는 **테스트 4개, 실패 0개, 오류 0개**입니다.

| 테스트 | 확인 내용 |
|---|---|
| sessionProfileAndPostFlow | 미로그인 401, 가입·로그인, 신규 프로필 8개 빈 초기값, 프로필 8개 저장·재조회, JSON 게시글 작성·조회, attachments 미반환, DELETE 405, 로그아웃 |
| invalidInputAndDuplicateAccountAreClientErrors | 중복 가입 409, 잘못된 로그인 401, 잘못된 가입 입력 400, 소개 길이 초과 400, 빈 제목 400 |
| newProfileFieldsRejectMissingAndOversizedValues | 추가된 4개 필드 각각의 누락·길이 초과 요청에 400 |
| removedAttachmentEndpointsAreUnavailable | Multipart 작성 요청 415, 첨부 다운로드 경로 404 |

변경된 백엔드를 실제 8080 포트로 실행했고, 실행 중인 프론트의 로그인 페이지가 HTTP 200, 프록시를 통한 미로그인 프로필 요청이 HTTP 401을 반환하는 것도 확인했습니다. 이번 8개 필드 전체 저장 검증은 자동 통합 테스트로 수행했으며 브라우저에서의 수동 입력 검증은 별도로 하지 않았습니다.

## 5. 팀원 실행 방법

필요 환경: Java 17, Maven, Node.js 22.12 이상 및 npm. 별도 DB 설치는 필요하지 않습니다.

저장소 루트에서 터미널 두 개를 사용합니다.

터미널 1 — 백엔드:

```bash
cd backend
mvn spring-boot:run
```

터미널 2 — 프론트:

```bash
cd frontend
cp .env.example .env
npm ci
npm run dev -- --open
```

`.env` 복사는 최초 설정 시 수행합니다. 이미 설정 파일이 있다면 비교 후 수정하세요.

```dotenv
VITE_USE_MOCK_API=false
VITE_API_BASE_URL=
```

프론트 주소: http://localhost:5173/login
백엔드 주소: http://localhost:8080

확인 순서: 회원가입 → 로그인 → 프로필 8개 항목 수정 → 프로필 재조회 → 게시글 작성 → 목록·상세 조회.
코드 변경 후 실행 중인 백엔드는 재시작해야 합니다. 종료는 각각의 서버 터미널에서 Control + C를 누릅니다. 기존 서버가 남아 있으면 포트 충돌이 발생하므로 중복 실행하지 않습니다.

## 6. 남은 사항과 현재 제약

- 학교 이메일 인증·재전송 API는 미구현입니다. 실제 API 모드에서는 가입 후 로그인 화면으로 이동하며 이메일 인증 완료를 의미하지 않습니다.
- H2 메모리 DB를 사용하므로 백엔드 종료·재시작 시 계정, 프로필, 게시글이 초기화됩니다. 영구 저장 DB는 별도 작업입니다.
- profileVisibility의 저장은 구현했지만 실제 검색 공개 제어는 이번 범위에 포함되지 않습니다.
- 관리자·첨부파일·게시글 삭제는 요구사항에서 제외했으므로 미구현 대기 항목으로 보지 않습니다.
- 현재 Security/CORS 및 CSRF 설정은 로컬 개발용입니다. 공개 배포용 인증 설정은 별도 검토가 필요합니다.

## 7. 변경 파일과 공유 상태

수정: `Profile.java`, `ProfileRequest.java`, `ProfileController.java`, `PostController.java`, `PostResponse.java`, `ApiErrors.java`, `application.yml`, `ApiIntegrationTest.java`, `backend/README.md`, `docs/LOCAL_DEVELOPMENT.md`.

삭제: `Attachment.java`, `AttachmentRepository.java`.

문서 작성 시점에 위 변경사항은 로컬에 있으며 커밋·푸시되지 않았습니다. 팀원 공유 시 소스·테스트·문서 변경과 삭제 파일을 함께 커밋해야 합니다. `.env`, `node_modules`, `dist`, `target`, 로컬 DB와 실행 로그는 Git에 올리지 않습니다.
