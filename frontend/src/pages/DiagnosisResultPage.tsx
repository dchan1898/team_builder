import { useCallback } from 'react';
import { Link, useParams } from 'react-router-dom';
import { getDiagnosisHistory, getDiagnosisResult, reasonLabel } from '../api/learningApi';
import { useRemote } from '../hooks/useRemote';
import StudyLayout from '../components/StudyLayout';
import RemoteNotice from '../components/RemoteNotice';
import AssessmentHistoryDetails from '../components/AssessmentHistoryDetails';

const STAGES: Record<string, string> = {
  BASIC: '기초',
  BEGINNER: '초급',
  INTERMEDIATE: '중급',
  ADVANCED: '고급',
};
function Result({ id }: { id?: string }) {
  const load = useCallback(async () => {
    if (id) return getDiagnosisResult(Number(id));
    const list = await getDiagnosisHistory();
    const completed = list
      .filter((d) => d.status === 'COMPLETED')
      .sort((a, b) => b.diagnosisId - a.diagnosisId);
    return completed.length ? getDiagnosisResult(completed[0].diagnosisId) : null;
  }, [id]);
  const { data, error, loading, retry } = useRemote(load);
  return (
    <StudyLayout>
      <p className="eyebrow">MY LEARNING STATUS</p>
      <h1>단계별 진단 결과</h1>
      <p>문제 풀이 기록을 바탕으로 예상한 단계별 학습 이해도를 확인해보세요.</p>
      {loading ? (
        <p role="status">결과를 불러오는 중입니다.</p>
      ) : error ? (
        <RemoteNotice error={error} retry={retry} />
      ) : !data ? (
        <div className="notice">
          완료된 진단이 없습니다. 학습진단에서 수준평가를 완료하면 결과를 확인할 수 있습니다.
        </div>
      ) : (
        <>
          <p>
            진단 회차 #{data.diagnosisId} · {data.timing === 'PRE' ? '사전' : '사후'} ·
            {data.assessmentMode === 'LEVEL' ? '수준평가' : '승급평가'}
          </p>
          <section className="study-card">
            <h2>{STAGES[data.stageId] ?? data.stageId}</h2>
            <AssessmentHistoryDetails details={data.details} />
            {data.stages.length === 0 ? (
              <p className="notice">단계별 결과가 아직 없습니다.</p>
            ) : (
              data.stages.map((s) => {
                const deferred = s.status === 'DEFERRED' || s.observedPosterior === null;
                return (
                  <div key={s.stageId}>
                    {s.reasonCodes.length > 0 && (
                      <ul>
                        {s.reasonCodes.map((r) => (
                          <li key={r}>{reasonLabel(r)}</li>
                        ))}
                      </ul>
                    )}
                    {deferred && (
                      <p className="muted">
                        아직 채점이 끝나지 않아 학습 상태에 반영하지 않았습니다.
                      </p>
                    )}
                  </div>
                );
              })
            )}
          </section>
        </>
      )}
      <div className="actions">
        <Link className="primary" to="/recommendations">
          추천 목록 보기
        </Link>
        <Link className="primary" to="/study-history">
          진단 이력
        </Link>
        <Link className="primary" to="/diagnosis">
          선택 화면으로 이동
        </Link>
      </div>
    </StudyLayout>
  );
}
export default function DiagnosisResultPage() {
  const { diagnosisId } = useParams();
  return <Result key={diagnosisId ?? 'latest'} id={diagnosisId} />;
}
