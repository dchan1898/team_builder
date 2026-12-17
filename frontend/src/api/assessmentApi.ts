import { apiRequest } from './apiClient';
import type { AssessmentMode, StageId } from '../data/assessmentPreview';

export type Difficulty = 'EASY' | 'MEDIUM' | 'HARD' | 'VERY_HARD';
export type Verdict = 'CORRECT' | 'INCORRECT' | 'NEEDS_REVIEW';

export interface StageAccess {
  stageId: StageId;
  levelUnlocked: boolean;
  promotionUnlocked: boolean;
  levelCompleted: number;
  promotionCompleted: number;
  activeRoundId: number | null;
  activeMode: AssessmentMode | null;
}

export interface AssessmentStart {
  diagnosisId: number;
  stageId: StageId;
  assessmentMode: AssessmentMode;
  runNumber: number;
  questionCount: number;
}

export interface AssessmentQuestion {
  diagnosisId: number;
  itemId: number;
  position: number;
  total: number;
  questionId: string;
  conceptId: string;
  difficulty: Difficulty;
  type: 'MULTIPLE_CHOICE' | 'SHORT_ANSWER';
  stem: string;
  code: string | null;
  choices: string[];
  needsReview: boolean;
  reviewAttemptsRemaining: number;
}

export interface NextQuestion {
  finished: boolean;
  question: AssessmentQuestion | null;
}

export interface GradeResult {
  diagnosisId: number;
  itemId: number;
  status: Verdict;
  correct: boolean | null;
  reason: string;
  observedPosterior: number | null;
  nextDifficulty: Difficulty | null;
  reviewAttemptsRemaining: number;
}

async function post<T>(path: string, body?: object): Promise<T> {
  return apiRequest<T>(path, {
    method: 'POST',
    headers: body ? { 'Content-Type': 'application/json' } : {},
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
}

export async function getAssessmentCatalog(): Promise<StageAccess[]> {
  return apiRequest<StageAccess[]>('/api/diagnoses/catalog');
}

export function startAssessment(stageId: StageId, assessmentMode: AssessmentMode) {
  return post<AssessmentStart>('/api/diagnoses', { stageId, assessmentMode });
}

export function nextAssessmentQuestion(diagnosisId: number) {
  return post<NextQuestion>(`/api/diagnoses/${diagnosisId}/next`);
}

export function submitAssessmentAnswer(
  diagnosisId: number,
  itemId: number,
  answer: string,
  submissionKey: string,
) {
  return post<GradeResult>(`/api/diagnoses/${diagnosisId}/items/${itemId}/answer`, {
    answer,
    submissionKey,
  });
}

export function retryAssessmentAnswer(diagnosisId: number, itemId: number) {
  return post<GradeResult>(`/api/diagnoses/${diagnosisId}/items/${itemId}/retry`);
}

export function finishAssessment(diagnosisId: number) {
  return post<unknown>(`/api/diagnoses/${diagnosisId}/finish`);
}
