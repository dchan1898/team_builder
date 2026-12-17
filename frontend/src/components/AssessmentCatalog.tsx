import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import StudyLayout from './StudyLayout';
import { STAGES } from '../data/assessmentPreview';
import type { StageId } from '../data/assessmentPreview';
import { getAssessmentCatalog } from '../api/assessmentApi';
import { getDiagnosisHistory } from '../api/learningApi';
import type { StageAccess } from '../api/assessmentApi';
import '../styles/Assessment.css';

export default function AssessmentCatalog() {
  const [selected, setSelected] = useState<StageId>('BASIC');
  const [access, setAccess] = useState<StageAccess[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  useEffect(() => {
    let active = true;
    getAssessmentCatalog()
      .then(async (data) => [data, await getDiagnosisHistory().catch(() => null)] as const)
      .then(([data, history]) => {
        if (!active) return;
        const latest = history?.reduce<(typeof history)[number] | undefined>(
          (recent, round) => (!recent || round.diagnosisId > recent.diagnosisId ? round : recent),
          undefined,
        );
        const activeStage = data.find((item) => item.levelUnlocked && item.activeRoundId != null);
        const lastStage =
          latest && data.find((item) => item.stageId === latest.stageId && item.levelUnlocked);
        setAccess(data);
        setSelected(lastStage?.stageId ?? activeStage?.stageId ?? 'BASIC');
      })
      .catch((error) => {
        if (active) setLoadError(error instanceof Error ? error.message : '평가 자격 조회 실패');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);
  const stage = STAGES.find((item) => item.id === selected)!;
  const selectedIndex = STAGES.findIndex((item) => item.id === selected);
  const actualUrl = (mode: 'LEVEL' | 'PROMOTION') =>
    `/diagnosis/solve?stage=${stage.id}&mode=${mode}`;
  const selectedAccess = access.find((item) => item.stageId === stage.id);

  return (
    <StudyLayout>
      <div className="assessment-page">
        <div className="study-title assessment-page-title">
          <div>
            <p className="eyebrow">LEARNING JOURNEY</p>
            <h1>파이썬 학습진단</h1>
            <p className="muted">지금의 학습 상태를 확인하고, 다음 배움을 준비해보세요.</p>
          </div>
          <div className="assessment-page-title-actions">
            <Link className="primary" to="/study-history">
              진단 이력 →
            </Link>
            <Link className="primary" to="/recommendations">
              추천 목록 보기
            </Link>
          </div>
        </div>
        {loading ? (
          <p className="notice" role="status">
            실제 진단 응시 자격을 조회하고 있습니다.
          </p>
        ) : loadError ? (
          <p className="notice" role="alert">
            평가 자격을 확인하지 못했습니다: {loadError}
          </p>
        ) : (
          <p className="notice" role="status">
            실제 승인 문항을 사용합니다. 승급평가는 연속 3회 수준평가의 성적 기준을 충족하면 열리며,
            한 번 열린 평가와 학습 단계는 다시 잠기지 않습니다.
          </p>
        )}

        <div className="assessment-catalog-layout">
          <section aria-label="학습 단계 선택" className="assessment-stages">
            {STAGES.map((item, index) => {
              const permission = access.find((a) => a.stageId === item.id);
              const locked = !permission?.levelUnlocked;
              return (
                <button
                  key={item.id}
                  type="button"
                  className={`assessment-stage ${item.id === selected ? 'is-selected' : ''}`}
                  aria-pressed={item.id === selected}
                  disabled={locked}
                  onClick={() => setSelected(item.id)}
                >
                  <span className="assessment-stage-number">
                    {String(index + 1).padStart(2, '0')}
                  </span>
                  <span className="assessment-stage-copy">
                    <strong>{item.name}</strong>
                    <span>{item.subtitle}</span>
                    <small>{item.concepts}</small>
                  </span>
                  <span className={`assessment-stage-status ${locked ? 'is-locked' : ''}`}>
                    {locked ? '잠김' : '응시 가능'}
                  </span>
                  {locked && index > 0 && (
                    <span className="assessment-lock-reason">
                      {STAGES[index - 1].name} 승급평가 통과 후 학습할 수 있어요.
                    </span>
                  )}
                </button>
              );
            })}
          </section>

          <section className="study-card assessment-selection" aria-label="선택한 단계의 평가">
            <p className="eyebrow">STEP {String(selectedIndex + 1).padStart(2, '0')}</p>
            <h2>{stage.name} 단계</h2>
            <p className="muted">{stage.concepts}</p>
            <div className="assessment-mode-card">
              <div>
                <h3>수준평가</h3>
                <span className="study-tag">계획 {stage.levelCount}</span>
              </div>
              <p>현재 단계의 학습 상태를 확인해요.</p>
              {selectedAccess?.levelUnlocked ? (
                <Link className="primary" to={actualUrl('LEVEL')}>
                  {selectedAccess.activeMode === 'LEVEL'
                    ? '진행 중인 수준평가 이어하기'
                    : '수준평가 시작'}
                </Link>
              ) : (
                <button disabled>수준평가 응시 불가</button>
              )}
              {selectedAccess && (
                <p className="assessment-help">완료한 수준평가 {selectedAccess.levelCompleted}회</p>
              )}
            </div>
            {stage.id !== 'ADVANCED' ? (
              <div className="assessment-mode-card">
                <div>
                  <h3>승급평가</h3>
                  <span className="study-tag">계획 {stage.promotionCount}</span>
                </div>
                <p>통과하면 {STAGES[selectedIndex + 1].name} 단계를 학습할 수 있어요.</p>
                {selectedAccess?.promotionUnlocked ? (
                  <Link className="primary" to={actualUrl('PROMOTION')}>
                    {selectedAccess.activeMode === 'PROMOTION'
                      ? '진행 중인 승급평가 이어하기'
                      : '승급평가 시작'}
                  </Link>
                ) : (
                  <>
                    <button disabled>승급평가 보기 · 잠김</button>
                    <p className="assessment-help">
                      연속 3회 수준평가의 최소 정답 수와 평균 성적을 충족하면 열립니다.
                    </p>
                  </>
                )}
                {selectedAccess && (
                  <p className="assessment-help">
                    완료한 승급평가 {selectedAccess.promotionCompleted}회
                  </p>
                )}
              </div>
            ) : (
              <p className="assessment-help">마지막 단계에서는 수준평가만 진행합니다.</p>
            )}
          </section>
        </div>
      </div>
    </StudyLayout>
  );
}
