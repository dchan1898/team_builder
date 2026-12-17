import StudyParticipation from '../components/StudyParticipation';
import { useEffect, useState } from 'react';
import { Link, useParams, useNavigate } from 'react-router-dom';
import { openChat } from '../api/chatApi';
import { getPost } from '../api/postApi';
import { getStudyDetails, formatSchedule } from '../api/studyContent';
import {
  applyToStudy,
  getApplicants,
  updateApplication,
  APPLICATION_LABELS,
} from '../api/applicationApi';
import type { StudyApplication, ApplicationStatus } from '../api/applicationApi';
import type { RecruitmentPost } from '../types/post';
import { USE_MOCK_API } from '../api/apiMode';
import StudyLayout from '../components/StudyLayout';
function Detail({ id }: { id: number }) {
  const navigate = useNavigate();
  async function startChat() {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      const room = await openChat(id);
      navigate(`/messages/${room.id}`);
    } catch (e) {
      setError(e instanceof Error ? e.message : '문의 시작 실패');
    } finally {
      setBusy(false);
    }
  }

  const [post, setPost] = useState<RecruitmentPost | null>(null),
    [error, setError] = useState(''),
    [notice, setNotice] = useState(''),
    [busy, setBusy] = useState(false),
    [applicants, setApplicants] = useState<StudyApplication[]>([]);
  async function refresh() {
    const p = await getPost(id);
    setPost(p);
    if (p.canManage) setApplicants(await getApplicants(id));
  }
  useEffect(() => {
    let active = true;
    getPost(id)
      .then(async (p) => {
        if (!active) return;
        setPost(p);
        if (p.canManage) {
          const a = await getApplicants(id);
          if (active) setApplicants(a);
        }
      })
      .catch((e) => {
        if (active) setError(e instanceof Error ? e.message : '조회 실패');
      });
    return () => {
      active = false;
    };
  }, [id]);
  async function action(applicationId?: number, status?: ApplicationStatus) {
    if (busy) return;
    setBusy(true);
    setError('');
    setNotice('');
    try {
      if (applicationId && status) await updateApplication(applicationId, status);
      else await applyToStudy(id);
      setNotice(
        applicationId ? '신청 상태를 변경했습니다.' : '신청했습니다. 개설자의 수락을 기다려주세요.',
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : '요청 실패');
    } finally {
      try {
        await refresh();
      } catch {
        setError('최신 상태를 불러오지 못했습니다. 새로고침해주세요.');
      }
      setBusy(false);
    }
  }
  const d = post ? getStudyDetails(post) : null;
  return (
    <StudyLayout>
      <Link to="/main">← 목록으로</Link>
      {error && (
        <p role="alert" className="notice">
          {error}
        </p>
      )}
      {notice && (
        <p role="status" className="notice">
          {notice}
        </p>
      )}
      {!post ? (
        !error && <p role="status">불러오는 중입니다.</p>
      ) : (
        <>
          <div className="study-title">
            <div>
              <span className="study-tag">{d?.topic ?? '기존 게시글'}</span>
              <h1>{post.title}</h1>
              <p>
                {post.author} · {post.date}
              </p>
            </div>
          </div>
          <div className="study-columns">
            <section>
              <div className="study-card">
                <h2>{d ? '이번 모임의 목표' : '게시글 내용'}</h2>
                <p className="preserve">{d?.goal ?? post.contents}</p>
                {d && (
                  <>
                    <h2>모임 설명</h2>
                    <p className="preserve">{d.description}</p>
                    <div className="tag-list">
                      {d.tags.map((t) => (
                        <span key={t}>#{t}</span>
                      ))}
                    </div>
                  </>
                )}
              </div>
              <div className="study-card">
                <h2>학습 방식과 멘토</h2>
                <p>
                  {(post.studyMode ?? d?.studyMode) === 'MENTOR_MENTEE'
                    ? '멘토·멘티 학습 · 자동 역할 지정'
                    : '일반 학습 · 멘토 후보 제안'}
                </p>
                {post.mentorCandidateUserIds?.length ? (
                  <p>
                    학습 이해도가 가장 높은 멘토 후보:{' '}
                    {post.mentorCandidateUserIds.map((id) => `사용자 #${id}`).join(', ')}
                  </p>
                ) : (
                  <p>아직 추천할 멘토 후보가 없습니다.</p>
                )}
                {(post.studyMode ?? d?.studyMode) === 'MENTOR_MENTEE' && (
                  <>
                    <h2>자동 지정 역할</h2>
                    {Object.keys(post.roles ?? {}).length ? (
                      <ul>
                        {Object.entries(post.roles ?? {}).map(([id, role]) => (
                          <li key={id}>
                            사용자 #{id} · {role === 'MENTOR' ? '멘토' : '멘티'}
                          </li>
                        ))}
                      </ul>
                    ) : (
                      <p>역할 지정을 위한 학습 정보가 아직 충분하지 않습니다.</p>
                    )}
                  </>
                )}
              </div>
              {post.canManage && (
                <div className="study-card">
                  <h2>참가 신청 관리</h2>
                  {applicants.length === 0 ? (
                    <p>아직 신청이 없습니다.</p>
                  ) : (
                    applicants.map((a) => (
                      <div className="study-card" key={a.id}>
                        <p>
                          {a.applicant} · {APPLICATION_LABELS[a.status]}
                        </p>
                        {a.status === 'PENDING' && (
                          <div className="actions">
                            <button disabled={busy} onClick={() => action(a.id, 'ACCEPTED')}>
                              수락
                            </button>
                            <button disabled={busy} onClick={() => action(a.id, 'REJECTED')}>
                              거절
                            </button>
                          </div>
                        )}
                      </div>
                    ))
                  )}
                </div>
              )}
            </section>
            <aside>
              <div className="study-card">
                <h2>일정·장소·정원</h2>
                {d ? (
                  <>
                    <p>{formatSchedule(d.startAt, d.endAt)}</p>
                    <p>{d.location}</p>
                    <p>
                      <StudyParticipation
                        confirmedCount={post.confirmedCount}
                        capacity={d.capacity}
                      />{' '}
                      <span className="muted">· 모집자 포함</span>
                    </p>
                  </>
                ) : (
                  <p>이전 게시글에는 스터디 조건이 없습니다.</p>
                )}
                {post.myApplicationStatus ? (
                  <p>내 신청: {APPLICATION_LABELS[post.myApplicationStatus]}</p>
                ) : null}
                {post.canManage ? (
                  <p>내가 개설한 모임입니다.</p>
                ) : post.myApplicationStatus ? (
                  <Link to="/studies/me">신청 확인·취소 →</Link>
                ) : (
                  <button
                    className="primary"
                    disabled={busy || USE_MOCK_API || post.recruitmentStatus !== 'OPEN'}
                    onClick={() => action()}
                  >
                    {busy ? '처리 중…' : '참가 신청'}
                  </button>
                )}
                <p className="muted">
                  {USE_MOCK_API
                    ? '참여는 실제 서버 모드에서 이용할 수 있습니다.'
                    : post.recruitmentStatus === 'LEGACY'
                      ? '이전 형식의 게시글은 신청을 지원하지 않습니다. 새 스터디를 작성해주세요.'
                      : post.recruitmentStatus === 'FULL'
                        ? '정원이 마감되었습니다.'
                        : post.recruitmentStatus === 'CLOSED'
                          ? '모임이 시작되어 모집이 종료됐습니다.'
                          : '수락 시 정원·시간 중복을 서버에서 검사합니다.'}
                </p>
              </div>
              {post.canManage ? (
                <Link to="/messages">받은 문의 확인 →</Link>
              ) : (
                post.recruitmentStatus !== 'LEGACY' && (
                  <button disabled={busy || USE_MOCK_API} onClick={startChat}>
                    작성자에게 질문하기
                  </button>
                )
              )}
              <p className="muted">
                새 문의는 모집 중에 시작할 수 있으며 기존 대화는 문의 목록에서 확인하세요.
              </p>
              <Link to="/diagnosis">학습진단 안내 →</Link>
            </aside>
          </div>
        </>
      )}
    </StudyLayout>
  );
}
export default function PostDetailPage() {
  const { postId } = useParams();
  const id = Number(postId);
  return Number.isSafeInteger(id) && id > 0 ? (
    <Detail key={id} id={id} />
  ) : (
    <StudyLayout>
      <p role="alert">잘못된 게시글 주소입니다.</p>
      <Link to="/main">목록으로</Link>
    </StudyLayout>
  );
}
