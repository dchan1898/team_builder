import { useEffect, useId, useState } from 'react';
import { Link } from 'react-router-dom';
import { getRecommendations, reasonLabel } from '../api/learningApi';
import type { Recommendations, StageId } from '../api/learningApi';
import { getPosts } from '../api/postApi';
import { getStudyDetails } from '../api/studyContent';
import { useRemote } from '../hooks/useRemote';
import RemoteNotice from './RemoteNotice';
import StudyParticipation from './StudyParticipation';

const MODES = ['level', 'mentor', 'topic'] as const;
type RecommendationMode = (typeof MODES)[number];
const PL_STAGES: { id: StageId; label: string }[] = [
  { id: 'BASIC', label: '기초' },
  { id: 'BEGINNER', label: '초급' },
  { id: 'INTERMEDIATE', label: '중급' },
  { id: 'ADVANCED', label: '고급' },
];
const TITLES = {
  level: '비슷한 수준',
  mentor: '멘토와 함께',
  topic: '같은 주제',
};
const DESCRIPTIONS = {
  level: '나와 학습 수준이 비슷한 모임을 찾아드려요.',
  mentor: '학습 수준이 높은 동료가 있는 모임을 찾아드려요.',
  topic: '같은 주제에서 학습 기록의 변화가 활발한 모임을 찾아드려요.',
};
const RECRUITMENT_LABELS = {
  OPEN: '모집 중',
  FULL: '정원 마감',
  CLOSED: '모집 종료',
  LEGACY: '',
};

export default function RecommendationPanel({ compact = false }: { compact?: boolean }) {
  const [basis, setBasis] = useState<StageId>();
  const [revision, setRevision] = useState(0);
  const [response, setResponse] = useState<{
    basis: StageId | undefined;
    revision: number;
    data: Recommendations | null;
    error: Error | null;
  } | null>(null);
  useEffect(() => {
    let active = true;
    getRecommendations(basis)
      .then((data) => {
        if (active) setResponse({ basis, revision, data, error: null });
      })
      .catch((error) => {
        if (active)
          setResponse((previous) => ({
            basis,
            revision,
            data: previous?.data ?? null,
            error: error instanceof Error ? error : new Error('추천을 불러오지 못했습니다.'),
          }));
      });
    return () => {
      active = false;
    };
  }, [basis, revision]);
  const current = response?.basis === basis && response?.revision === revision;
  const loading = !current;
  const error = current ? (response?.error ?? null) : null;
  const data = current && !error ? (response?.data ?? null) : null;
  const unlockedStages = response?.data?.unlockedStages ?? [];
  const selectedBasis = basis ?? response?.data?.basisStage ?? '';
  const retry = () => setRevision((n) => n + 1);
  const {
    data: posts,
    error: postsError,
    loading: postsLoading,
    retry: retryPosts,
  } = useRemote(getPosts);
  const [mode, setMode] = useState<RecommendationMode>('level');
  const [availableOnly, setAvailableOnly] = useState(false);
  const [capacity, setCapacity] = useState('');
  const tabId = useId();
  const filtering = availableOnly || capacity !== '';
  const section = data?.[mode];
  const postsById = new Map(posts?.map((post) => [post.id, post] as const));
  const visibleItems = (section?.items ?? [])
    .filter((item) => {
      if (!filtering) return true;
      const post = postsById.get(item.postId);
      if (!post) return false;
      return (
        (!availableOnly || post.recruitmentStatus === 'OPEN') &&
        (capacity === '' || post.capacity === Number(capacity))
      );
    })
    .slice(0, compact ? 1 : 3);
  const stageLabel = PL_STAGES.find((stage) => stage.id === selectedBasis)?.label;
  const conditionSummary = [
    stageLabel ?? '단계 확인 필요',
    capacity ? `정원 ${capacity}명` : '전체 인원',
    availableOnly ? '모집 중' : '',
  ]
    .filter(Boolean)
    .join(' · ');

  return (
    <div
      className={`recommendation-panel${compact ? ' recommendation-panel-compact' : ''}`}
      aria-label="AI 스터디 추천"
    >
      {compact && (
        <div className="recommendation-intro">
          <p className="recommendation-eyebrow">AI 스터디 추천</p>
          <h2>나에게 맞는 스터디</h2>
          <p>어떤 동료와 함께 공부하고 싶나요?</p>
        </div>
      )}
      <section className="study-card recommendation-section">
        <div className="recommendation-tabs" role="tablist" aria-label="AI 추천 유형">
          {MODES.map((tab, index) => (
            <button
              type="button"
              role="tab"
              key={tab}
              id={tabId + '-' + tab}
              aria-selected={tab === mode}
              aria-controls={tabId + '-panel'}
              tabIndex={tab === mode ? 0 : -1}
              onClick={() => setMode(tab)}
              onKeyDown={(event) => {
                const nextIndex =
                  event.key === 'ArrowRight'
                    ? (index + 1) % MODES.length
                    : event.key === 'ArrowLeft'
                      ? (index + MODES.length - 1) % MODES.length
                      : event.key === 'Home'
                        ? 0
                        : event.key === 'End'
                          ? MODES.length - 1
                          : -1;
                if (nextIndex < 0) return;
                event.preventDefault();
                const next = MODES[nextIndex];
                setMode(next);
                document.getElementById(tabId + '-' + next)?.focus();
              }}
            >
              {TITLES[tab]}
            </button>
          ))}
        </div>
        <div role="tabpanel" id={tabId + '-panel'} aria-labelledby={tabId + '-' + mode}>
          <p className="recommendation-description">{DESCRIPTIONS[mode]}</p>
          <details className="recommendation-conditions">
            <summary>
              <svg
                className="recommendation-filter-icon"
                viewBox="0 0 24 24"
                fill="none"
                aria-hidden="true"
              >
                <path d="M4 7h16M4 17h16M9 4v6m6 4v6" />
              </svg>
              <span className="recommendation-condition-copy">
                <strong>추천 조건</strong>
                <span>{conditionSummary}</span>
              </span>
              <svg
                className="recommendation-chevron"
                viewBox="0 0 24 24"
                fill="none"
                aria-hidden="true"
              >
                <path d="m6 9 6 6 6-6" />
              </svg>
            </summary>
            <div className="recommendation-filter-body">
              <div className="recommendation-filter-selects">
                <label>
                  학습 단계
                  <select
                    value={selectedBasis}
                    disabled={!unlockedStages.length}
                    onChange={(event) => setBasis(event.target.value as StageId)}
                  >
                    {selectedBasis === '' && (
                      <option value="" disabled>
                        선택 불가
                      </option>
                    )}
                    {PL_STAGES.map((stage) => (
                      <option
                        key={stage.id}
                        value={stage.id}
                        disabled={!unlockedStages.includes(stage.id)}
                      >
                        {stage.label}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  모임 정원
                  <select value={capacity} onChange={(event) => setCapacity(event.target.value)}>
                    <option value="">전체 인원</option>
                    <option value="2">2명</option>
                    <option value="3">3명</option>
                    <option value="4">4명</option>
                  </select>
                </label>
              </div>
              <label className="recommendation-open-only">
                <input
                  type="checkbox"
                  checked={availableOnly}
                  onChange={(event) => setAvailableOnly(event.target.checked)}
                />
                모집 중인 모임만 보기
              </label>
            </div>
          </details>
          <div className="recommendation-results">
            {loading ? (
              <p className="recommendation-empty" role="status">
                추천 모임을 찾고 있어요.
              </p>
            ) : error ? (
              <RemoteNotice error={error} retry={retry} />
            ) : !section ? (
              <p className="recommendation-empty">
                추천을 불러오지 못했어요. 잠시 후 다시 확인해주세요.
              </p>
            ) : section.status === 'UNAVAILABLE' ? (
              <div className="recommendation-empty">
                <strong>추천을 준비하고 있어요</strong>
                <ul>
                  {section.reasonCodes.map((code) => (
                    <li key={code}>{reasonLabel(code)}</li>
                  ))}
                </ul>
                {mode === 'level' && <Link to="/diagnosis/result">학습진단 확인하기 →</Link>}
              </div>
            ) : filtering && postsLoading ? (
              <p className="recommendation-empty" role="status">
                모집 정보를 불러오는 중입니다.
              </p>
            ) : filtering && postsError ? (
              <RemoteNotice error={postsError} retry={retryPosts} />
            ) : visibleItems.length === 0 ? (
              <p className="recommendation-empty">
                {filtering
                  ? '조건에 맞는 모임이 없어요. 추천 조건을 바꿔보세요.'
                  : '아직 추천할 모임이 없어요. 스터디 목록에서 직접 찾아보세요.'}
              </p>
            ) : (
              visibleItems.map((item, index) => {
                const post = postsById.get(item.postId);
                const details = post ? getStudyDetails(post) : null;
                const status = post?.recruitmentStatus;
                return (
                  <article className="recommendation-item" key={item.postId}>
                    <div className="recommendation-item-heading">
                      <span className="recommendation-pick">추천 {index + 1}</span>
                      {status && RECRUITMENT_LABELS[status] && (
                        <span
                          className={`recommendation-status${status === 'OPEN' ? ' is-open' : ''}`}
                        >
                          {RECRUITMENT_LABELS[status]}
                        </span>
                      )}
                    </div>
                    <h3>
                      <Link to={'/post/' + item.postId}>
                        {item.title ?? '스터디 #' + item.postId}
                      </Link>
                    </h3>
                    {mode === 'mentor' && !!item.mentorCandidateUserIds?.length && (
                      <p className="recommendation-mentor">
                        멘토 후보 {item.mentorCandidateUserIds.length}명
                      </p>
                    )}
                    {details && (
                      <div className="recommendation-item-meta">
                        <span>{details.location}</span>
                        <StudyParticipation
                          confirmedCount={post?.confirmedCount}
                          capacity={details.capacity}
                        />
                      </div>
                    )}
                    <Link className="recommendation-item-link" to={'/post/' + item.postId}>
                      모임 살펴보기 <span aria-hidden="true">→</span>
                    </Link>
                  </article>
                );
              })
            )}
          </div>
        </div>
      </section>
      {compact && (
        <Link className="recommendation-more" to="/recommendations">
          추천 모임 전체 보기 <span aria-hidden="true">→</span>
        </Link>
      )}
      {!compact && data && (
        <p className="muted">최근 추천 {new Date(data.calculatedAt).toLocaleString('ko-KR')}</p>
      )}
    </div>
  );
}
