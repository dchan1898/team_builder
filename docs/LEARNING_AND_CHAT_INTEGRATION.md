# 진단·추천 화면, 1대1 문의, 프로필 디자인 변경사항

2026-11-16. 작업 브랜치 soohwan. 기존 경로와 스터디·참여 기능을 유지합니다.

## 완료 범위

- /diagnosis/result: 본인 진단 이력의 완료 회차 중 가장 큰 diagnosisId의 결과 표시
- /diagnosis/result/{diagnosisId}: 선택 회차 결과 표시
- /study-history: 사전·사후 이력, 완료 회차의 결과 링크
- /recommendations 및 홈: level/topic 결과와 근거를 별도 영역에 표시
- /messages, /messages/{roomId}: 받은/보낸 1대1 문의 목록·메시지 이력·텍스트 전송
- 모집글 상세: 작성자에게 질문하기 또는 개설자의 받은 문의 링크
- /profile, /profile/edit: 기존 스터디 디자인에 맞춘 조회·편집 화면

진단·추천 계산 서버와 문항 응시는 미구현입니다. 위 학습 화면은 계약에 맞춘 API 클라이언트와 표시 로직이며 실제 학습 결과 생성 기능의 완료를 뜻하지 않습니다.
404/501은 미연동 안내, 결과 경로의 404는 해당 결과 없음 또는 미연동으로 안내합니다. 빈 배열·추천 불가·판단 보류·401·서버 오류·잘못된 응답 형식을 구분합니다.
프론트에서 예시 진단 결과·추천을 실제 결과처럼 생성하지 않습니다. 테스트용 응답은 검증 스크립트에서만 사용합니다.

## 프로필 디자인 정리

- 기존 녹색 강조색·흰색 카드·공통 메뉴를 사용하고 고정 너비·높이의 회색 폼을 제거했습니다.
- 조회 화면은 이름·대학·전공 요약과 학습 소개·활동 조건 카드로 나눴습니다.
- 편집 화면은 기본 정보·학습 소개·활동 조건으로 구분하며 좁은 화면에서는 한 열로 배치합니다.
- 빈 항목 안내, 조회 중·실패·재시도, 자기소개 글자 수, 저장 중 중복 제출 방지, 저장 완료 안내를 추가했습니다.
- 조회 실패 시 편집 폼을 열지 않아 빈 값으로 기존 정보를 덮어쓰는 상황을 방지합니다. 저장 실패 시 입력값은 유지합니다.
- GET/PUT /api/profile/me와 기존 8개 문자열 필드(name, university, major, desiredRole, techStack, introduction, availability, profileVisibility)는 유지합니다.
- 기존 서버의 길이 제한에 맞춰 자기소개는 1000자, 나머지 필드는 255자로 입력을 제한합니다.
- desiredRole은 자유 소개이며 멘토·멘티 자동 역할 판정이나 학교 인증·검색 공개 권한을 새로 구현한 것은 아닙니다.

## AI 담당자와 확정할 계약

현재 learningApi.ts가 기대하는 임시 계약입니다. 다른 형태로 확정되면 이 파일의 어댑터부터 변경합니다.

GET /api/diagnoses/me → 배열:

```json
[{"diagnosisId":101,"type":"PRE","status":"COMPLETED","completedAt":"2026-11-16T14:00:00+09:00"}]
```

type: PRE/POST, status: IN_PROGRESS/COMPLETED. completedAt은 선택 사항입니다.

GET /api/diagnoses/{id}/result:

```json
{
  "diagnosisId":101,
  "parameterVersion":"bkt-v1",
  "concepts":[{"conceptId":"PY_FUNCTION","estimate":null,"evidenceCount":1,"status":"DEFERRED","reasonCodes":["INSUFFICIENT_RESPONSES"]}]
}
```

estimate는 null 또는 0~1 범위의 수치입니다. null 또는 DEFERRED이면 확률 막대를 표시하지 않고 판단 보류로 안내합니다. 0과 null을 구분합니다.
추정치를 시험 점수나 성적 인증으로 표현하지 않습니다. 근거 수·사유·버전을 표시하며 개인 결과는 서버에서도 본인만 접근 가능해야 합니다.

GET /api/recommendations/me?topicId=1:

```json
{
  "level":{"status":"UNAVAILABLE","reasonCodes":["LEVEL_EVIDENCE_INSUFFICIENT"],"items":[]},
  "topic":{"status":"AVAILABLE","reasonCodes":[],"items":[{"postId":20,"title":"함수 연습","reason":"관심 주제와 관련됩니다.","reasonCodes":["RELATED_TOPIC"]}]},
  "algorithmVersion":"recommendation-v1",
  "calculatedAt":"2026-11-16T14:00:00+09:00"
}
```

title과 reason은 선택 사항입니다. 제목이 없으면 스터디 번호로 연결합니다. status는 AVAILABLE/UNAVAILABLE이며 UNAVAILABLE에는 items가 비어 있어야 합니다.
AVAILABLE의 빈 목록은 추천 불가와 다릅니다. 두 모드의 점수는 합산하지 않으며 주제 추천은 수준 적합을 보장하지 않습니다.
파이썬 topicId=1은 인계 초안 기준의 임시 값입니다. 아직 실제 주제 테이블에 연결된 ID가 아니므로 데이터 담당자와 확정이 필요합니다.
유사 수준/주제 검색 필터 네 조합, 역할 판정, 사후 진단 생성은 이번 화면 연결 범위에 포함하지 않습니다.

## 실제 구현한 채팅 API

세션·쿠키 인증을 유지합니다. WebSocket 대신 화면이 보이는 동안 약 3초마다 새 메시지를 조회합니다.

| 메서드 | 경로 | 동작 |
|---|---|---|
| POST | /api/posts/{postId}/chat-room | 모집글별 작성자-문의자 방 생성 또는 기존 방 반환, 200 |
| GET | /api/chat-rooms | 본인 방 목록 |
| GET | /api/chat-rooms/{id} | 본인 방 상세 |
| GET | /api/chat-rooms/{id}/messages?afterId=0 | ID 오름차순 커서 조회, 최대 50개 |
| POST | /api/chat-rooms/{id}/messages | 메시지 전송, 200 |

방 응답: id, postId, postTitle, counterpart(상대 이메일), canSend, updatedAt.
메시지 응답: id, content, mine, clientMessageId, createdAt.
이력 응답: items, nextCursor, hasMore. 처음 50개부터 읽고 hasMore이면 다음 커서로 이어 읽습니다.

전송 요청:

```json
{"content":"함수 초보도 참여할 수 있나요?","clientMessageId":"f15c7c34-8f53-4f1c-9283-cbf37072895c"}
```

메시지는 공백만 입력할 수 없고 최대 2000자입니다. clientMessageId는 영문·숫자·하이픈으로 최대 64자입니다.
클라이언트는 실패한 같은 메시지 재전송에 동일 키를 사용합니다. 서버는 같은 방·발신자·키를 중복 저장하지 않고 기존 응답을 반환합니다. 같은 키로 다른 내용은 409입니다.
송신 응답의 ID만으로 수신 커서를 앞당기지 않으므로 그 사이에 온 상대 메시지를 누락하지 않습니다.

## 채팅 규칙과 권한

- 로그인 사용자만 접근합니다. 문의자와 해당 글 개설자만 상세·이력·전송을 사용할 수 있습니다.
- 본인에게 방을 생성할 수 없습니다. 개설자는 받은 문의 목록에서 답변합니다.
- user(문의자) → post 잠금과 unique(post_id, requester_id)로 중복 방 생성을 방지합니다.
- 새 방은 구조화된 스터디가 시작 전이고 정원에 여유가 있을 때만 생성합니다.
- 기존 방은 정원 마감 후에도 다시 열 수 있고 모임 시작 전까지 전송할 수 있습니다.
- 모임 시작 이후 기존 방은 조회만 가능합니다. 현재 스터디에는 수동 모집 종료 상태가 별도로 없습니다.
- 문의로 참가가 확정되지 않습니다. 신청·수락은 별도 흐름입니다.
- 파일·사진·읽음 표시·푸시·단체 채팅은 제외합니다. 모의 모드에서는 채팅 성공을 흉내내지 않습니다.
- 삭제·차단·운영 신고 및 운영용 요청 제한은 추가 구현 대상입니다.
- 서버는 현재 H2 메모리 DB이므로 재시작하면 방과 메시지도 초기화됩니다.

## 검증

- mvn test: 기존 8개 + 채팅 3개, 총 11개 통과
- 채팅 검증: 401/403, 본인 방 중복/동시 생성, 당사자 송수신, 동일 키 재시도, 다른 내용 키 충돌, 빈 메시지/길이/커서 오류, 50개 페이지 경계, 시작 이후 조회 전용
- Vite 프록시를 통한 실제 HTTP 송수신·중복 전송 방지·외부 사용자 403 확인
- 브라우저에서 로그인 → 문의 목록 → 양쪽 메시지 표시, 진단 API 미연동 안내 확인
- 프로필 조회·편집 화면 표시, 입력과 자기소개 글자 수 갱신, 취소 시 저장되지 않는 동작 확인
- npm run build 및 npm run lint 통과
- npm run check:learning: 응답 형식, null과 0 구분, 확률 범위, 추천 목록 분리, 미연동/401/500, 모의 모드 차단 검증

학습 API의 실제 결과로 하는 전체 브라우저 인수시험은 담당자 서버 구현 후 진행해야 합니다. 자체 모델이나 추천 성능 검증을 수행한 것은 아닙니다.
