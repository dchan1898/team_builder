import type { ReactNode } from 'react';
import type { AssessmentDetails, HistoryDifficulty } from '../api/learningApi';
import '../styles/Assessment.css';

const DIFFICULTIES: Record<HistoryDifficulty, string> = {
  EASY: '쉬움',
  MEDIUM: '보통',
  HARD: '어려움',
  VERY_HARD: '매우 어려움',
};
const STAGES: Record<string, string> = {
  BASIC: '기초',
  BEGINNER: '초급',
  INTERMEDIATE: '중급',
  ADVANCED: '고급',
};
const percent = (value: number) => (value * 100).toFixed(1) + '%';

export default function AssessmentHistoryDetails({
  details,
  action,
}: {
  details: AssessmentDetails;
  action?: ReactNode;
}) {
  const { beforePosterior, afterPosterior, items, unlock } = details;
  let correct = 0,
    incorrect = 0,
    correctStreak = 0,
    incorrectStreak = 0;
  let maxCorrect = 0,
    maxIncorrect = 0;
  for (const item of items) {
    if (item.correct === true) {
      correct++;
      correctStreak++;
      incorrectStreak = 0;
      maxCorrect = Math.max(maxCorrect, correctStreak);
    } else if (item.correct === false) {
      incorrect++;
      incorrectStreak++;
      correctStreak = 0;
      maxIncorrect = Math.max(maxIncorrect, incorrectStreak);
    } else {
      correctStreak = 0;
      incorrectStreak = 0;
    }
  }
  const pending = items.length - correct - incorrect;
  const delta =
    afterPosterior === null ? null : Math.round((afterPosterior - beforePosterior) * 1000) / 10;
  const composition = (Object.keys(DIFFICULTIES) as HistoryDifficulty[])
    .map((d) => ({
      label: DIFFICULTIES[d],
      count: items.filter((item) => item.difficulty === d).length,
    }))
    .filter((d) => d.count > 0)
    .map((d) => d.label + ' ' + d.count + '개')
    .join(' · ');
  const target =
    unlock?.target === 'PROMOTION'
      ? '승급평가'
      : unlock
        ? STAGES[unlock.target] + ' 단계 평가'
        : null;

  return (
    <div className="assessment-history-details">
      <p>
        <strong>학습 이해도 변화: </strong>
        {percent(beforePosterior)} →{' '}
        {afterPosterior === null
          ? '판정 보류'
          : percent(afterPosterior) + ' / ' + (delta! > 0 ? '+' : '') + delta!.toFixed(1) + '%p'}
      </p>
      <p className="assessment-help">
        학습 이해도는 문제 풀이 기록을 바탕으로 예상한 학습 상태입니다.
      </p>
      <p>
        <strong>문항 난이도 구성: </strong>
        {composition || '출제 문항 없음'}
      </p>
      {items.length > 0 && (
        <div className="assessment-history-sequence">
          <table aria-label="문항별 난이도 및 정오답 순서">
            <tbody>
              <tr>
                <th scope="row">번호</th>
                {items.map((item) => (
                  <th scope="col" key={item.position}>
                    {item.position}
                  </th>
                ))}
              </tr>
              <tr>
                <th scope="row">난이도</th>
                {items.map((item) => (
                  <td key={item.position}>{DIFFICULTIES[item.difficulty]}</td>
                ))}
              </tr>
              <tr>
                <th scope="row">결과</th>
                {items.map((item) => (
                  <td
                    key={item.position}
                    className={
                      item.correct === true
                        ? 'history-correct'
                        : item.correct === false
                          ? 'history-incorrect'
                          : ''
                    }
                  >
                    {item.correct === true ? '정답' : item.correct === false ? '오답' : '보류'}
                  </td>
                ))}
              </tr>
            </tbody>
          </table>
        </div>
      )}
      <p>
        <strong>
          총 출제 문항 {items.length}개 중 {correct}개 정답, {incorrect}개 오답
        </strong>
        {pending > 0 && ', ' + pending + '개 미확정'}
      </p>
      <p className="assessment-history-streaks">
        <span>최대 연속 정답: {maxCorrect}연속</span>
        <span>최대 연속 오답: {maxIncorrect}연속</span>
      </p>
      {unlock && (
        <div className="assessment-result-condition">
          <strong>
            {target}
            {unlock.unlocked ? ' 응시가능!' : ' 해금까지'} ( {unlock.completed} / 3 )
          </strong>
          {!unlock.unlocked && (
            <p>연속 회차별 최소 정답 수와 3회 평균 기준을 모두 충족해야 해금됩니다.</p>
          )}
          <p>해당 평가 종료 시점 기준</p>
        </div>
      )}
      {action}
    </div>
  );
}
