import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { createPost } from '../api/postApi';
import type { StudyDetails } from '../api/studyContent';
import StudyLayout from '../components/StudyLayout';
export default function PostCreatePage() {
  const nav = useNavigate();
  const [title, setTitle] = useState(''),
    [tags, setTags] = useState(''),
    [busy, setBusy] = useState(false),
    [error, setError] = useState('');
  const [scheduleNegotiable, setScheduleNegotiable] = useState(false);
  const [locationNegotiable, setLocationNegotiable] = useState(false);
  const [d, setD] = useState<StudyDetails>({
    topic: '파이썬 기초',
    tags: [],
    goal: '',
    description: '',
    location: '',
    capacity: 4,
    startAt: '',
    endAt: '',
    studyMode: 'GENERAL',
  });
  function update<K extends keyof StudyDetails>(key: K, value: StudyDetails[K]) {
    setD((v) => ({ ...v, [key]: value }));
  }
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (busy) return;
    setError('');
    if (!title.trim() || !d.goal.trim() || !d.description.trim()) {
      setError('제목·목표·설명을 입력해주세요.');
      return;
    }
    if (!locationNegotiable && !d.location.trim()) {
      setError('장소를 입력하거나 추후 협의를 선택해주세요.');
      return;
    }
    if (
      !scheduleNegotiable &&
      (!Number.isFinite(+new Date(d.startAt)) ||
        !Number.isFinite(+new Date(d.endAt)) ||
        +new Date(d.startAt) <= Date.now() ||
        +new Date(d.endAt) <= +new Date(d.startAt))
    ) {
      setError('미래의 시작 시각과 그 이후의 종료 시각을 선택해주세요.');
      return;
    }
    const details = {
      ...d,
      startAt: scheduleNegotiable ? '' : d.startAt,
      endAt: scheduleNegotiable ? '' : d.endAt,
      location: locationNegotiable ? '추후 협의' : d.location.trim(),
      tags: [
        ...new Set(
          tags
            .split(',')
            .map((t) => t.trim())
            .filter(Boolean),
        ),
      ],
    };
    if (details.tags.length > 10 || details.tags.some((t) => t.length > 30)) {
      setError('태그는 최대 10개, 각각 30자 이하로 입력해주세요.');
      return;
    }
    setBusy(true);
    try {
      const p = await createPost(title.trim(), d.description, details);
      nav(`/post/${p.id}`);
    } catch (e) {
      setError(e instanceof Error ? e.message : '저장 실패');
    } finally {
      setBusy(false);
    }
  }
  return (
    <StudyLayout>
      <p className="eyebrow">CREATE A STUDY</p>
      <h1>스터디 모집글 작성</h1>
      <p>함께 공부할 목표를 알려주세요. 시간과 장소는 모임을 만든 뒤 협의해도 좋아요.</p>
      <form className="study-form" onSubmit={submit}>
        <fieldset disabled={busy}>
          <label>
            제목
            <input
              required
              maxLength={200}
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </label>
          <div className="form-grid">
            <label>
              주제
              <select value={d.topic} onChange={(e) => update('topic', e.target.value)}>
                <option value="파이썬 기초">파이썬</option>
                <option>영어</option>
                <option>기타</option>
              </select>
            </label>
            <label>
              태그 · 쉼표로 구분
              <input maxLength={300} value={tags} onChange={(e) => setTags(e.target.value)} />
            </label>
          </div>
          <label>
            이번 모임의 목표
            <input
              required
              maxLength={500}
              value={d.goal}
              onChange={(e) => update('goal', e.target.value)}
              placeholder="함수 문제 5개 풀고 풀이 나누기"
            />
          </label>
          <label>
            설명·현재 학습 범위
            <textarea
              required
              maxLength={8000}
              value={d.description}
              onChange={(e) => update('description', e.target.value)}
            />
          </label>
          <section className="study-arrangement" aria-labelledby="study-schedule-title">
            <div className="study-arrangement-heading">
              <h2 id="study-schedule-title">모임 일정</h2>
              <label className="study-arrangement-toggle">
                <input
                  type="checkbox"
                  checked={scheduleNegotiable}
                  onChange={(e) => setScheduleNegotiable(e.target.checked)}
                />
                일정 추후 협의
              </label>
            </div>
            {scheduleNegotiable ? (
              <p className="study-arrangement-help">
                참여할 동료들과 이야기한 뒤 날짜와 시간을 정해요.
              </p>
            ) : (
              <div className="form-grid">
                <label>
                  시작 일시
                  <input
                    required
                    type="datetime-local"
                    value={d.startAt}
                    onChange={(e) => update('startAt', e.target.value)}
                  />
                </label>
                <label>
                  종료 일시
                  <input
                    required
                    type="datetime-local"
                    value={d.endAt}
                    onChange={(e) => update('endAt', e.target.value)}
                  />
                </label>
              </div>
            )}
          </section>
          <section className="study-arrangement" aria-labelledby="study-location-title">
            <div className="study-arrangement-heading">
              <h2 id="study-location-title">모임 장소</h2>
              <label className="study-arrangement-toggle">
                <input
                  type="checkbox"
                  checked={locationNegotiable}
                  onChange={(e) => setLocationNegotiable(e.target.checked)}
                />
                장소 추후 협의
              </label>
            </div>
            {locationNegotiable ? (
              <p className="study-arrangement-help">
                참여할 동료들과 이야기한 뒤 만날 장소를 정해요.
              </p>
            ) : (
              <label>
                오프라인 장소
                <input
                  required
                  maxLength={255}
                  value={d.location}
                  onChange={(e) => update('location', e.target.value)}
                />
              </label>
            )}
          </section>
          <label>
            정원 · 모집자 포함
            <select value={d.capacity} onChange={(e) => update('capacity', Number(e.target.value))}>
              {[2, 3, 4].map((n) => (
                <option key={n} value={n}>
                  {n}명
                </option>
              ))}
            </select>
          </label>
          <div className="study-card">
            <h2>학습 방식</h2>
            <label>
              <input
                type="radio"
                name="studyMode"
                checked={d.studyMode === 'GENERAL'}
                onChange={() => update('studyMode', 'GENERAL')}
              />{' '}
              일반 학습 · 멘토 후보 제안
            </label>
            <label>
              <input
                type="radio"
                name="studyMode"
                checked={d.studyMode === 'MENTOR_MENTEE'}
                onChange={() => update('studyMode', 'MENTOR_MENTEE')}
              />{' '}
              멘토·멘티 학습 · 역할 자동 지정
            </label>
          </div>
          <p className="notice">
            참가 신청은 개설자의 수락 후 확정됩니다. 정원과 확정된 일정의 중복을 확인합니다. 협의할
            일정은 참여자끼리 먼저 확인해주세요. 파이썬 기초는 학습 진단 결과를 바탕으로 모임을
            추천합니다.
            {d.topic !== '파이썬 기초' && ' 이 주제는 수준 진단·자동 역할 판단 대상이 아닙니다.'}
          </p>
          {error && (
            <p role="alert" className="form-error">
              {error}
            </p>
          )}
          <div className="actions">
            <Link to="/main">취소</Link>
            <button className="primary" type="submit">
              {busy ? '저장 중…' : '모집글 등록'}
            </button>
          </div>
        </fieldset>
      </form>
    </StudyLayout>
  );
}
