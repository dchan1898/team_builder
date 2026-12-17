import StudyParticipation from '../components/StudyParticipation';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import StudyLayout from '../components/StudyLayout';
import {
  getMyApplications,
  getMyStudies,
  updateApplication,
  APPLICATION_LABELS,
} from '../api/applicationApi';
import type { StudyApplication } from '../api/applicationApi';
import type { RecruitmentPost } from '../types/post';
import { formatSchedule } from '../api/studyContent';

export default function MyStudiesPage() {
  const [apps, setApps] = useState<StudyApplication[]>([]);
  const [studies, setStudies] = useState<RecruitmentPost[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState<number | null>(null);
  const [error, setError] = useState('');

  async function load() {
    const [a, s] = await Promise.all([getMyApplications(), getMyStudies()]);
    setApps(a);
    setStudies(s);
  }

  useEffect(() => {
    let active = true;

    Promise.all([getMyApplications(), getMyStudies()])
      .then(([a, s]) => {
        if (active) {
          setApps(a);
          setStudies(s);
        }
      })
      .catch((e) => {
        if (active) {
          setError(e instanceof Error ? e.message : '조회 실패');
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });

    return () => {
      active = false;
    };
  }, []);

  async function cancel(id: number) {
    if (busy) return;

    setBusy(id);
    setError('');

    try {
      await updateApplication(id, 'CANCELLED');
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : '취소 실패');
    } finally {
      setBusy(null);
    }
  }

  return (
    <StudyLayout>
      <h1>신청 스터디 확인</h1>
      <p>개설하거나 참여 확정된 스터디와 신청 내역을 확인하세요.</p>

      {error && (
        <p role="alert" className="notice">
          {error}
        </p>
      )}

      {loading ? (
        <p role="status">불러오는 중입니다.</p>
      ) : (
        <div className="study-columns">
          <section>
            <h2>개설·참여 확정 스터디</h2>

            {studies.length === 0 && !error && <p>아직 확정된 스터디가 없습니다.</p>}

            {studies.map((s) => (
              <article className="study-card" key={s.id}>
                <span className="study-tag">{s.canManage ? '내가 개설' : '참여 확정'}</span>
                <h2>
                  <Link to={`/post/${s.id}`}>{s.title}</Link>
                </h2>
                <p>{formatSchedule(s.startAt ?? '', s.endAt ?? '')}</p>

                <div className="study-meta">
                  <span>{s.location}</span>
                  {s.capacity != null && (
                    <StudyParticipation confirmedCount={s.confirmedCount} capacity={s.capacity} />
                  )}
                </div>

                {s.canManage && <Link to={`/post/${s.id}`}>신청 관리 →</Link>}
              </article>
            ))}
          </section>

          <aside>
            <h2>내 신청 이력</h2>

            {apps.length === 0 && !error && <p>신청 이력이 없습니다.</p>}

            {apps.map((a) => (
              <article className="study-card" key={a.id}>
                <h2>
                  <Link to={`/post/${a.postId}`}>{a.postTitle}</Link>
                </h2>
                <p>{APPLICATION_LABELS[a.status]}</p>

                {(a.status === 'PENDING' || a.status === 'ACCEPTED') && (
                  <button disabled={busy !== null} onClick={() => cancel(a.id)}>
                    {busy === a.id ? '취소 중…' : '신청 취소'}
                  </button>
                )}
              </article>
            ))}

            <p className="muted">
              스터디 시작 전까지 신청을 취소할 수 있습니다. 취소·거절된 신청은 다시 신청할 수
              없습니다.
            </p>
          </aside>
        </div>
      )}
    </StudyLayout>
  );
}
