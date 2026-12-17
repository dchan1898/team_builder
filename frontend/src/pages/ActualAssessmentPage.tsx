import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { ApiError } from '../api/apiClient';
import StudyLayout from '../components/StudyLayout';
import AssessmentDifficulty from '../components/AssessmentDifficulty';
import { MODE_LABELS, STAGES, isStageId } from '../data/assessmentPreview';
import type { AssessmentMode, StageId } from '../data/assessmentPreview';
import {
  finishAssessment,
  nextAssessmentQuestion,
  retryAssessmentAnswer,
  startAssessment,
  submitAssessmentAnswer,
} from '../api/assessmentApi';
import type { AssessmentQuestion, GradeResult } from '../api/assessmentApi';
import '../styles/Assessment.css';

type Phase = 'LOADING' | 'QUESTION' | 'GRADING' | 'FEEDBACK' | 'REVIEW' | 'ERROR';
type PendingSubmission = { itemId: number; answer: string; key: string };

function ActualSession({ stageId, mode }: { stageId: StageId; mode: AssessmentMode }) {
  const navigate = useNavigate();
  const [phase, setPhase] = useState<Phase>('LOADING');
  const [roundId, setRoundId] = useState<number | null>(null);
  const [runNumber, setRunNumber] = useState(1);
  const [question, setQuestion] = useState<AssessmentQuestion | null>(null);
  const [draft, setDraft] = useState('');
  const [grade, setGrade] = useState<GradeResult | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const pending = useRef<PendingSubmission | null>(null);
  const gradingInProgress = useRef(false);
  const heading = useRef<HTMLHeadingElement>(null);
  const stage = STAGES.find((item) => item.id === stageId)!;

  useEffect(() => {
    let active = true;
    async function initialize() {
      try {
        const started = await startAssessment(stageId, mode);
        if (!active) return;
        setRoundId(started.diagnosisId);
        setRunNumber(started.runNumber);
        const next = await nextAssessmentQuestion(started.diagnosisId);
        if (!active) return;
        if (next.finished) {
          await finishAssessment(started.diagnosisId);
          if (active) navigate(`/diagnosis/result/${started.diagnosisId}`, { replace: true });
        } else if (next.question) {
          setQuestion(next.question);
          setPhase(next.question.needsReview ? 'REVIEW' : 'QUESTION');
        } else {
          throw new Error('서버에서 다음 문항을 제공하지 않았습니다.');
        }
      } catch (e) {
        if (!active) return;
        setError(e instanceof Error ? e.message : '평가를 시작하지 못했습니다.');
        setPhase('ERROR');
      }
    }
    void initialize();
    return () => {
      active = false;
    };
  }, [stageId, mode, navigate]);

  useEffect(() => {
    heading.current?.focus();
  }, [phase, question?.itemId]);

  async function advance() {
    if (roundId == null || busy) return;
    setBusy(true);
    setError('');
    setPhase('LOADING');
    try {
      const next = await nextAssessmentQuestion(roundId);
      if (next.finished) {
        await finishAssessment(roundId);
        navigate(`/diagnosis/result/${roundId}`, { replace: true });
      } else if (next.question) {
        pending.current = null;
        setQuestion(next.question);
        setDraft('');
        setGrade(null);
        setPhase(next.question.needsReview ? 'REVIEW' : 'QUESTION');
      } else {
        throw new Error('발급 가능한 문항이 없습니다.');
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : '다음 문항을 불러오지 못했습니다.');
      setPhase('ERROR');
    } finally {
      setBusy(false);
    }
  }

  function showGrade(result: GradeResult) {
    setGrade(result);
    setPhase(result.status === 'NEEDS_REVIEW' ? 'REVIEW' : 'FEEDBACK');
  }

  // Let React display the busy overlay before starting a potentially fast HTTP request.
  // This is not an artificial grading delay: the overlay persists until the server replies.
  async function showGradingScreen() {
    if (document.visibilityState !== 'visible') return;
    await new Promise<void>((resolve) => {
      requestAnimationFrame(() => requestAnimationFrame(() => resolve()));
    });
  }

  function gradingRequestError(error: unknown): string {
    if (error instanceof ApiError && error.status === 503) {
      return '서술형 AI 채점 서비스에 연결할 수 없습니다. 백엔드의 OPENAI_API_KEY 및 AI_GRADING_MODEL 설정과 실행 상태를 확인해주세요. 이 답안은 채점되지 않았습니다.';
    }
    return error instanceof Error ? error.message : '채점 요청에 실패했습니다.';
  }

  async function submitAnswer(answer: string) {
    if (!question || roundId == null || busy || gradingInProgress.current || !answer.trim()) return;
    const work =
      pending.current?.itemId === question.itemId
        ? pending.current
        : { itemId: question.itemId, answer, key: crypto.randomUUID() };
    pending.current = work;
    gradingInProgress.current = true;
    setBusy(true);
    setError('');
    setPhase('GRADING');
    try {
      await showGradingScreen();
      showGrade(await submitAssessmentAnswer(roundId, question.itemId, work.answer, work.key));
    } catch (e) {
      setError(gradingRequestError(e));
      setPhase('ERROR');
    } finally {
      gradingInProgress.current = false;
      setBusy(false);
    }
  }

  async function retryGrade() {
    if (!question || roundId == null || busy || gradingInProgress.current) return;
    gradingInProgress.current = true;
    setBusy(true);
    setPhase('GRADING');
    setError('');
    try {
      await showGradingScreen();
      showGrade(await retryAssessmentAnswer(roundId, question.itemId));
    } catch (e) {
      setError(gradingRequestError(e));
      setPhase('REVIEW');
    } finally {
      gradingInProgress.current = false;
      setBusy(false);
    }
  }

  async function finishDeferred() {
    if (roundId == null || busy) return;
    setBusy(true);
    try {
      await finishAssessment(roundId);
      navigate(`/diagnosis/result/${roundId}`, { replace: true });
    } catch (e) {
      setError(e instanceof Error ? e.message : '진단을 종료하지 못했습니다.');
    } finally {
      setBusy(false);
    }
  }

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void submitAnswer(draft);
  }

  return (
    <StudyLayout>
      <div className="assessment-page assessment-solve-page">
        <Link className="assessment-back" to="/diagnosis">
          ← 학습 단계 목록으로
        </Link>
        <div className="assessment-session-heading">
          <div>
            <span className="study-tag">{stage.name} 단계</span>
            <h1>
              {MODE_LABELS[mode]} · {runNumber}회차
            </h1>
          </div>
          <span className="assessment-demo-label">실제 승인 문항</span>
        </div>

        {question && (
          <div className="assessment-progress">
            <div>
              <strong>{question.position}번 문제</strong>
              <span>
                {String(question.position).padStart(2, '0')} /{' '}
                {String(question.total).padStart(2, '0')}
              </span>
            </div>
            <progress max={question.total} value={question.position} aria-label="현재 문항 진행" />
            <div className="assessment-step-dots" aria-label="문항별 진행 상태">
              {Array.from({ length: question.total }, (_, index) => (
                <span
                  key={index}
                  className={
                    index + 1 < question.position
                      ? 'is-done'
                      : index + 1 === question.position
                        ? 'is-current'
                        : ''
                  }
                >
                  {index + 1}
                </span>
              ))}
            </div>
          </div>
        )}

        {phase === 'LOADING' && (
          <section className="study-card assessment-state-card" role="status">
            <div className="assessment-spinner" aria-hidden="true" />
            <h2 ref={heading} tabIndex={-1}>
              승인 문항을 불러오는 중입니다
            </h2>
          </section>
        )}

        {phase === 'QUESTION' && question && (
          <section className="study-card assessment-question-card">
            <div className="assessment-question-type">
              <span>
                {question.type === 'MULTIPLE_CHOICE'
                  ? `${question.choices.length}지 객관식`
                  : '서술형'}{' '}
                · {question.conceptId}
              </span>
              <AssessmentDifficulty difficulty={question.difficulty} />
            </div>
            <h2 ref={heading} tabIndex={-1}>
              {question.stem}
            </h2>
            {question.code && (
              <pre className="assessment-code">
                <code>{question.code}</code>
              </pre>
            )}
            {question.type === 'MULTIPLE_CHOICE' ? (
              <>
                <p className="assessment-help">보기를 선택하면 서버에서 정오답을 판정합니다.</p>
                <div className="assessment-choices" aria-label="답안 선택지">
                  {question.choices.map((option, index) => (
                    <button
                      type="button"
                      key={index}
                      disabled={busy}
                      onClick={() => void submitAnswer(String(index + 1))}
                    >
                      <span className="assessment-choice-number">{index + 1}</span>
                      <span>{option}</span>
                      <span className="assessment-choice-arrow" aria-hidden="true">
                        →
                      </span>
                    </button>
                  ))}
                </div>
              </>
            ) : (
              <form onSubmit={onSubmit} className="assessment-answer-form">
                <label htmlFor="actual-answer">나의 답안</label>
                <textarea
                  id="actual-answer"
                  value={draft}
                  onChange={(e) => setDraft(e.target.value)}
                  maxLength={10000}
                  rows={5}
                  spellCheck={false}
                  placeholder="답안을 입력해주세요. Python 코드는 텍스트로 입력합니다."
                />
                <div className="assessment-answer-meta">
                  <span>모범답안과 채점 기준은 서버에서 보호합니다.</span>
                  <span>{draft.length.toLocaleString()} / 10,000자</span>
                </div>
                <div className="actions">
                  <button className="primary" type="submit" disabled={busy || !draft.trim()}>
                    답안 제출 →
                  </button>
                </div>
              </form>
            )}
          </section>
        )}

        {phase === 'GRADING' && (
          <section
            className="study-card assessment-state-card assessment-grading-overlay"
            role="status"
            aria-busy="true"
            aria-live="polite"
          >
            <div className="assessment-spinner" aria-hidden="true" />
            <h2 ref={heading} tabIndex={-1}>
              {question?.type === 'SHORT_ANSWER'
                ? '서술형 답안 채점 중…'
                : '정오답을 확인하고 있어요'}
            </h2>
            <p>채점 응답을 기다리고 있습니다. 답안이 처리되는 동안 다른 조작은 할 수 없습니다.</p>
            <p className="muted">
              외부 AI 요청은 최대 8초 대기합니다. 응답이 먼저 도착하면 즉시 정답·오답·답변 대기를
              표시합니다.
            </p>
          </section>
        )}

        {phase === 'FEEDBACK' && grade && (
          <section
            className={`study-card assessment-state-card ${
              grade.status === 'CORRECT' ? 'assessment-correct' : 'assessment-incorrect'
            }`}
          >
            <div className="assessment-outcome-icon" aria-hidden="true">
              {grade.status === 'CORRECT' ? '✓' : '×'}
            </div>
            <h2 ref={heading} tabIndex={-1}>
              {grade.status === 'CORRECT' ? '정답' : '오답'}
            </h2>
            {grade.observedPosterior != null && (
              <>
                <p className="muted">
                  현재 단계의 학습 이해도: {(grade.observedPosterior * 100).toFixed(1)}%
                </p>
                <p className="assessment-help">문제 풀이 기록을 바탕으로 예상한 학습 상태입니다.</p>
              </>
            )}
            {grade.nextDifficulty && (
              <p className="assessment-help">
                다음 출제 목표 난이도: <AssessmentDifficulty difficulty={grade.nextDifficulty} />
              </p>
            )}
            <button
              className="primary"
              type="button"
              disabled={busy}
              onClick={() => void advance()}
            >
              {question?.position === question?.total ? '평가 종료 · 결과 확인' : '다음 문항으로 →'}
            </button>
          </section>
        )}

        {phase === 'REVIEW' && question && (
          <section className="study-card assessment-state-card" role="alert">
            <div className="assessment-outcome-icon assessment-pending" aria-hidden="true">
              …
            </div>
            <h2 ref={heading} tabIndex={-1}>
              답변 대기
            </h2>
            <p>{grade?.reason ?? '답안 판정이 보류되었습니다.'}</p>
            <p>정답·오답을 확정하지 않았으며 학습 상태에도 반영하지 않았습니다.</p>
            <p className="assessment-help">
              남은 재채점 가능 횟수:{' '}
              {grade?.reviewAttemptsRemaining ?? question.reviewAttemptsRemaining}
            </p>
            {error && <p className="form-error">{error}</p>}
            {(grade?.reviewAttemptsRemaining ?? question.reviewAttemptsRemaining) > 0 ? (
              <button className="primary" disabled={busy} onClick={() => void retryGrade()}>
                채점 다시 요청
              </button>
            ) : (
              <button className="primary" disabled={busy} onClick={() => void finishDeferred()}>
                판정 보류로 평가 종료
              </button>
            )}
          </section>
        )}

        {phase === 'ERROR' && (
          <section className="study-card assessment-state-card" role="alert">
            <h2 ref={heading} tabIndex={-1}>
              평가 요청을 완료하지 못했습니다
            </h2>
            <p className="form-error">{error}</p>
            {roundId == null ? (
              <Link to="/diagnosis">평가 목록으로 돌아가기</Link>
            ) : (
              <button
                className="primary"
                onClick={() => {
                  if (pending.current) void submitAnswer(pending.current.answer);
                  else void advance();
                }}
              >
                다시 시도
              </button>
            )}
          </section>
        )}
      </div>
    </StudyLayout>
  );
}

export default function ActualAssessmentPage() {
  const [params] = useSearchParams();
  const stageId = params.get('stage');
  const mode = params.get('mode');
  if (
    !isStageId(stageId) ||
    (mode !== 'LEVEL' && mode !== 'PROMOTION') ||
    (stageId === 'ADVANCED' && mode === 'PROMOTION')
  ) {
    return (
      <StudyLayout>
        <section className="study-card">
          <h1>평가 정보가 올바르지 않습니다.</h1>
          <Link to="/diagnosis">단계 목록으로 돌아가기</Link>
        </section>
      </StudyLayout>
    );
  }
  return (
    <ActualSession key={`${stageId}-${mode}`} stageId={stageId} mode={mode as AssessmentMode} />
  );
}
