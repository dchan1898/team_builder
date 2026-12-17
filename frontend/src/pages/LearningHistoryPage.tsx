import { Link, useLocation, useNavigate } from 'react-router-dom';
import StudyLayout from '../components/StudyLayout';
import RemoteNotice from '../components/RemoteNotice';
import { getDiagnosisHistory } from '../api/learningApi';
import type { DiagnosisSummary } from '../api/learningApi';
import { useRemote } from '../hooks/useRemote';
import AssessmentHistoryDetails from '../components/AssessmentHistoryDetails';

const STAGES: Record<string, string> = {
  BASIC: '기초',
  BEGINNER: '초급',
  INTERMEDIATE: '중급',
  ADVANCED: '고급',
};

export function HistoryEntry({ diagnosis: d }: { diagnosis: DiagnosisSummary }) {
  const finished = d.status === 'COMPLETED';
  const resultLink = finished && (
    <Link className="diagnosis-history-link" to={`/diagnosis/result/${d.diagnosisId}`}>
      결과 보기
    </Link>
  );
  return (
    <details className="study-card diagnosis-history-entry">
      <summary>
        <strong>
          {STAGES[d.stageId] ?? d.stageId} · {d.timing === 'PRE' ? '사전' : '사후'} ·{' '}
          {d.assessmentMode === 'LEVEL' ? '수준평가' : '승급평가'} #{d.diagnosisId}
        </strong>
        <span className="diagnosis-history-meta">
          {finished ? '완료' : '진행 중'}
          {d.completedAt && ' · ' + new Date(d.completedAt).toLocaleString('ko-KR')}
        </span>
        <span className="diagnosis-history-toggle" aria-hidden="true">
          <span className="history-expand">펼치기 ▾</span>
          <span className="history-collapse">접기 ▴</span>
        </span>
      </summary>
      <div className="diagnosis-history-body">
        {d.details ? (
          <AssessmentHistoryDetails details={d.details} action={resultLink} />
        ) : (
          resultLink
        )}
      </div>
    </details>
  );
}

export default function LearningHistoryPage() {
  const { data, error, loading, retry } = useRemote(getDiagnosisHistory);
  const navigate = useNavigate();
  const location = useLocation();
  return (
    <StudyLayout>
      <section className="diagnosis-history-page">
        <div className="assessment-page-title-actions" style={{ justifyContent: 'space-between' }}>
          <h1>학습진단 이력</h1>
          <button
            type="button"
            className="primary"
            onClick={() => (location.key === 'default' ? navigate('/diagnosis') : navigate(-1))}
          >
            ← 뒤로가기
          </button>
        </div>
        <p className="diagnosis-history-description">
          사전·사후 시점과 수준·승급 평가 유형을 구분하여 확인합니다. 단순 상태 차이로 학습 효과를
          단정하지 않습니다.
        </p>
        {loading ? (
          <p role="status">불러오는 중입니다.</p>
        ) : error ? (
          <RemoteNotice error={error} retry={retry} />
        ) : !data?.length ? (
          <p className="notice">아직 진단 이력이 없습니다.</p>
        ) : (
          <div className="diagnosis-history-list">
            {data.map((d) => (
              <HistoryEntry key={d.diagnosisId} diagnosis={d} />
            ))}
          </div>
        )}
      </section>
    </StudyLayout>
  );
}
