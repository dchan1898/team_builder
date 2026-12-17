import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { getPosts } from '../api/postApi';
import { getStudyDetails, formatSchedule } from '../api/studyContent';
import type { RecruitmentPost } from '../types/post';
import RecommendationPanel from '../components/RecommendationPanel';
import StudyLayout from '../components/StudyLayout';
import StudyParticipation from '../components/StudyParticipation';
import '../styles/StudyDiscovery.css';

const TOPICS = ['', '파이썬', '영어', '기타'];

function topicCategory(topic?: string) {
  if (topic === '파이썬' || topic === '파이썬 기초') return '파이썬';
  if (topic === '영어') return '영어';
  return '기타';
}

const STATUS_LABELS = {
  OPEN: '모집 중',
  FULL: '정원 마감',
  CLOSED: '모집 종료',
  LEGACY: '기존 게시글',
};

function MainPageContent() {
  const [posts, setPosts] = useState<RecruitmentPost[]>([]);
  const [query, setQuery] = useState('');
  const [topic, setTopic] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  useEffect(() => {
    let active = true;
    getPosts()
      .then((data) => {
        if (active) setPosts(data);
      })
      .catch((e) => {
        if (active) setError(e instanceof Error ? e.message : '목록 조회 실패');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);
  const visible = posts.filter((post) => {
    const details = getStudyDetails(post);
    return (
      (!topic || topicCategory(details?.topic) === topic) &&
      [
        post.title,
        details?.description ?? post.contents,
        details?.goal ?? '',
        details?.tags.join(' ') ?? '',
      ]
        .join(' ')
        .toLowerCase()
        .includes(query.toLowerCase())
    );
  });

  return (
    <StudyLayout>
      <div className="study-title discovery-hero">
        <div>
          <p className="eyebrow">FIND YOUR STUDY</p>
          <h1>
            충주
            <br />
            <span>같이공부</span>
          </h1>
          <p className="discovery-intro">관심 주제와 일정이 맞는 스터디를 찾아보세요.</p>
        </div>
        <Link className="primary discovery-create" to="/post/create">
          <span aria-hidden="true">＋</span> 스터디 만들기
        </Link>
      </div>
      <div className="study-columns discovery-columns">
        <section aria-label="스터디 모집글">
          <label className="discovery-search">
            <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <circle cx="10.5" cy="10.5" r="6.5" />
              <path d="m15.5 15.5 5 5" />
            </svg>
            <span className="discovery-sr-only">주제·태그·목표 검색</span>
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="주제, 내용 검색하기"
            />
          </label>
          <div className="discovery-topics" role="group" aria-label="스터디 주제">
            {TOPICS.map((value) => (
              <button
                key={value}
                type="button"
                aria-pressed={topic === value}
                onClick={() => setTopic(value)}
              >
                {value || '전체'}
              </button>
            ))}
          </div>
          <div className="discovery-list-heading">
            <h2>스터디 목록 {!(loading || error) && <span>{visible.length}</span>}</h2>
          </div>
          {loading ? (
            <div className="notice" role="status">
              목록을 불러오는 중입니다.
            </div>
          ) : error ? (
            <div role="alert" className="notice">
              {error}
              <div className="actions">
                <Link to="/login">로그인 확인</Link>
                <button onClick={() => window.location.reload()}>다시 시도</button>
              </div>
            </div>
          ) : (
            <>
              {visible.map((post) => {
                const details = getStudyDetails(post);
                const status = post.recruitmentStatus;
                return (
                  <article className="study-card discovery-card" key={post.id}>
                    <div className="discovery-card-top">
                      <span className="study-tag">{details?.topic ?? '기존 게시글'}</span>
                      {status && (
                        <span className={`discovery-status ${status === 'OPEN' ? 'is-open' : ''}`}>
                          <span aria-hidden="true" />
                          {STATUS_LABELS[status]}
                        </span>
                      )}
                    </div>
                    <h2>
                      <Link to={`/post/${post.id}`}>{post.title}</Link>
                    </h2>
                    <p className="preview-text discovery-goal">{details?.goal ?? post.contents}</p>
                    {details && (
                      <>
                        <div className="tag-list">
                          {details.tags.map((tag) => (
                            <span key={tag}>#{tag}</span>
                          ))}
                        </div>
                        <p className="discovery-schedule">
                          {formatSchedule(details.startAt, details.endAt)}
                        </p>
                      </>
                    )}
                    <div className="study-meta discovery-card-meta">
                      <span className="discovery-location">
                        {details?.location ?? `${post.author} · ${post.date}`}
                      </span>
                      {details && (
                        <StudyParticipation
                          confirmedCount={post.confirmedCount}
                          capacity={details.capacity}
                        />
                      )}
                    </div>
                    <div className="discovery-card-footer">
                      <span>
                        {post.author} · {post.date}
                      </span>
                      <Link to={`/post/${post.id}`}>
                        상세 보기 <span aria-hidden="true">→</span>
                      </Link>
                    </div>
                  </article>
                );
              })}
              {visible.length === 0 && (
                <div className="notice">조건에 맞는 모임이 없습니다. 검색 조건을 바꿔보세요.</div>
              )}
            </>
          )}
        </section>
        <aside className="discovery-aside">
          <RecommendationPanel compact />
          <p className="muted">학습진단과 AI 추천은 현재 파이썬 스터디에서 이용할 수 있어요.</p>
        </aside>
      </div>
    </StudyLayout>
  );
}

export default function MainPage() {
  const location = useLocation();
  return <MainPageContent key={location.key} />;
}
