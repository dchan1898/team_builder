import { apiRequest, ApiError } from './apiClient';
import { USE_MOCK_API } from './apiMode';

// Contract: AI/specs/integration-contract.json (stage-based BKT, not per concept).
export class LearningUnavailable extends Error {}
export type DiagnosisTiming = 'PRE' | 'POST';
export type AssessmentMode = 'LEVEL' | 'PROMOTION';
export type StageId = 'BASIC' | 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED';
export type DiagnosisStatus = 'IN_PROGRESS' | 'COMPLETED';
export type StageStatus = 'AVAILABLE' | 'DEFERRED';

export type HistoryDifficulty = 'EASY' | 'MEDIUM' | 'HARD' | 'VERY_HARD';
export interface AssessmentDetails {
  beforePosterior: number;
  afterPosterior: number | null;
  items: { position: number; difficulty: HistoryDifficulty; correct: boolean | null }[];
  unlock: { target: 'PROMOTION' | StageId; completed: number; unlocked: boolean } | null;
}
export interface DiagnosisSummary {
  diagnosisId: number;
  timing: DiagnosisTiming;
  assessmentMode: AssessmentMode;
  stageId: StageId;
  status: DiagnosisStatus;
  completedAt?: string | null;
  details: AssessmentDetails | null;
}
export interface StageResult {
  stageId: StageId;
  observedPosterior: number | null;
  nextQuestionPrior: number | null;
  evidenceCount: number;
  status: StageStatus;
  reasonCodes: string[];
}
export interface ConceptEvidence {
  conceptId: string;
  evidenceCount: number;
}
export interface DiagnosisResult {
  diagnosisId: number;
  timing: DiagnosisTiming;
  assessmentMode: AssessmentMode;
  stageId: StageId;
  parameterVersion: string;
  stages: StageResult[];
  details: AssessmentDetails;
  conceptEvidence?: ConceptEvidence[];
}
export interface RecommendationItem {
  postId: number;
  title?: string;
  reason?: string;
  reasonCodes: string[];
  mentorCandidateUserIds?: number[];
}
export interface RecommendationSection {
  status: 'AVAILABLE' | 'UNAVAILABLE';
  reasonCodes: string[];
  items: RecommendationItem[];
}
export interface Recommendations {
  level: RecommendationSection;
  mentor: RecommendationSection;
  topic: RecommendationSection;
  algorithmVersion: string;
  calculatedAt: string;
  basisStage: StageId;
  unlockedStages: StageId[];
}
const STAGES: StageId[] = ['BASIC', 'BEGINNER', 'INTERMEDIATE', 'ADVANCED'];
const MODES: AssessmentMode[] = ['LEVEL', 'PROMOTION'];
const TIMES: DiagnosisTiming[] = ['PRE', 'POST'];
function object(x: unknown): x is Record<string, unknown> {
  return !!x && typeof x === 'object' && !Array.isArray(x);
}
function strings(x: unknown): x is string[] {
  return Array.isArray(x) && x.every((i) => typeof i === 'string');
}
function id(x: unknown): x is number {
  return typeof x === 'number' && Number.isSafeInteger(x) && x > 0;
}
function probability(x: unknown): x is number | null {
  return x === null || (typeof x === 'number' && Number.isFinite(x) && x >= 0 && x <= 1);
}
function assessmentDetails(x: unknown): x is AssessmentDetails {
  return (
    object(x) &&
    typeof x.beforePosterior === 'number' &&
    probability(x.beforePosterior) &&
    probability(x.afterPosterior) &&
    Array.isArray(x.items) &&
    x.items.every(
      (item, i) =>
        object(item) &&
        item.position === i + 1 &&
        ['EASY', 'MEDIUM', 'HARD', 'VERY_HARD'].includes(String(item.difficulty)) &&
        (item.correct === null || typeof item.correct === 'boolean'),
    ) &&
    (x.unlock === null ||
      (object(x.unlock) &&
        ['PROMOTION', ...STAGES].includes(String(x.unlock.target)) &&
        Number.isInteger(x.unlock.completed) &&
        Number(x.unlock.completed) >= 0 &&
        Number(x.unlock.completed) <= 3 &&
        typeof x.unlock.unlocked === 'boolean' &&
        x.unlock.unlocked === (x.unlock.completed === 3)))
  );
}
function invalid(): never {
  throw new Error('학습 API 응답 형식이 계약과 다릅니다. 담당자와 규격을 확인해주세요.');
}
async function request(path: string): Promise<unknown> {
  if (USE_MOCK_API && path.startsWith('/api/recommendations/'))
    throw new LearningUnavailable(
      '학습 결과·추천은 실제 서버 연결이 필요합니다. 모의 결과를 표시하지 않습니다.',
    );
  try {
    return await apiRequest<unknown>(path);
  } catch (e) {
    if (e instanceof ApiError && (e.status === 404 || e.status === 501))
      throw new LearningUnavailable(
        path.endsWith('/result')
          ? '진단 결과를 불러오지 못했습니다. 진단 이력에서 다시 확인해주세요.'
          : '학습 정보를 불러오지 못했습니다. 잠시 후 다시 확인해주세요.',
      );
    throw e;
  }
}
export async function getDiagnosisHistory(): Promise<DiagnosisSummary[]> {
  const data = await request('/api/diagnoses/me');
  if (
    !Array.isArray(data) ||
    !data.every(
      (x) =>
        object(x) &&
        id(x.diagnosisId) &&
        TIMES.includes(x.timing as DiagnosisTiming) &&
        MODES.includes(x.assessmentMode as AssessmentMode) &&
        STAGES.includes(x.stageId as StageId) &&
        ['IN_PROGRESS', 'COMPLETED'].includes(String(x.status)) &&
        (x.status === 'COMPLETED' ? assessmentDetails(x.details) : x.details === null) &&
        (x.completedAt == null ||
          (typeof x.completedAt === 'string' && Number.isFinite(Date.parse(x.completedAt)))),
    )
  )
    invalid();
  return data as DiagnosisSummary[];
}
export async function getDiagnosisResult(diagnosisId: number): Promise<DiagnosisResult> {
  if (!id(diagnosisId)) throw new Error('잘못된 진단 번호입니다.');
  const d = await request(`/api/diagnoses/${diagnosisId}/result`);
  if (
    !object(d) ||
    d.diagnosisId !== diagnosisId ||
    !TIMES.includes(d.timing as DiagnosisTiming) ||
    !MODES.includes(d.assessmentMode as AssessmentMode) ||
    !STAGES.includes(d.stageId as StageId) ||
    typeof d.parameterVersion !== 'string' ||
    !d.parameterVersion ||
    !assessmentDetails(d.details) ||
    !Array.isArray(d.stages) ||
    !d.stages.every(
      (s) =>
        object(s) &&
        STAGES.includes(s.stageId as StageId) &&
        probability(s.observedPosterior) &&
        probability(s.nextQuestionPrior) &&
        Number.isInteger(s.evidenceCount) &&
        Number(s.evidenceCount) >= 0 &&
        ['AVAILABLE', 'DEFERRED'].includes(String(s.status)) &&
        strings(s.reasonCodes) &&
        (s.status !== 'DEFERRED' || s.observedPosterior === null) &&
        (s.status !== 'AVAILABLE' || s.observedPosterior !== null),
    ) ||
    (d.conceptEvidence != null &&
      (!Array.isArray(d.conceptEvidence) ||
        !d.conceptEvidence.every(
          (c) =>
            object(c) &&
            typeof c.conceptId === 'string' &&
            /^PY-(BAS|BEG|INT|ADV)-[0-9]{2}$/.test(c.conceptId) &&
            Number.isInteger(c.evidenceCount) &&
            Number(c.evidenceCount) >= 0 &&
            !('estimate' in c) &&
            !('observedPosterior' in c),
        )))
  )
    invalid();
  return d as unknown as DiagnosisResult;
}
export async function getRecommendations(stage?: StageId): Promise<Recommendations> {
  const d = await request(
    '/api/recommendations/me' + (stage ? '?stage=' + encodeURIComponent(stage) : ''),
  );
  const section = (x: unknown) =>
    object(x) &&
    ['AVAILABLE', 'UNAVAILABLE'].includes(String(x.status)) &&
    strings(x.reasonCodes) &&
    Array.isArray(x.items) &&
    x.items.every(
      (i) =>
        object(i) &&
        id(i.postId) &&
        strings(i.reasonCodes) &&
        (i.reason == null || typeof i.reason === 'string') &&
        (i.title == null || typeof i.title === 'string') &&
        (i.mentorCandidateUserIds == null ||
          (Array.isArray(i.mentorCandidateUserIds) && i.mentorCandidateUserIds.every(id))),
    ) &&
    (x.status !== 'UNAVAILABLE' || x.items.length === 0);
  if (
    !object(d) ||
    !section(d.level) ||
    !section(d.mentor) ||
    !section(d.topic) ||
    typeof d.algorithmVersion !== 'string' ||
    typeof d.calculatedAt !== 'string' ||
    !Number.isFinite(Date.parse(d.calculatedAt)) ||
    !STAGES.includes(d.basisStage as StageId) ||
    !Array.isArray(d.unlockedStages) ||
    d.unlockedStages.length < 1 ||
    d.unlockedStages.length > STAGES.length ||
    !d.unlockedStages.every((s, i) => s === STAGES[i]) ||
    !d.unlockedStages.includes(d.basisStage) ||
    (stage != null && d.basisStage !== stage)
  )
    invalid();
  return d as unknown as Recommendations;
}
export const REASONS: Record<string, string> = {
  INSUFFICIENT_RESPONSES: '아직 풀이 기록이 부족해요',
  CONFLICTING_EVIDENCE: '풀이 결과만으로 학습 상태를 판단하기 어려워요',
  LEVEL_EVIDENCE_INSUFFICIENT: '학습 수준을 파악할 풀이 기록이 부족해요',
  UNSUPPORTED_TOPIC: '이 주제는 학습진단을 지원하지 않아요',
  RELATED_TOPIC: '관심 주제와 관련',
  SIMILAR_LEVEL: '모임의 평균 학습 이해도가 나와 비슷해요',
  HIGHEST_PL_MENTOR: '학습 이해도가 가장 높은 참여자를 멘토 후보로 추천해요',
  PL_CHANGE_ACTIVITY: '모임 참여자들의 학습 이해도 변화 횟수가 많아요',
  NO_CANDIDATES: '조건에 맞는 후보 없음',
};
export const reasonLabel = (code: string) => REASONS[code] ?? '추천 이유를 확인할 수 없습니다.';
