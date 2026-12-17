import type { Difficulty } from '../api/assessmentApi';

const LABELS: Record<Difficulty, string> = {
  EASY: '쉬움',
  MEDIUM: '보통',
  HARD: '어려움',
  VERY_HARD: '매우 어려움',
};

export default function AssessmentDifficulty({ difficulty }: { difficulty: Difficulty }) {
  return (
    <span
      className={`assessment-difficulty assessment-difficulty-${difficulty.toLowerCase()}`}
      aria-label={`문항 난이도: ${LABELS[difficulty]}`}
    >
      난이도 · {LABELS[difficulty]}
    </span>
  );
}
