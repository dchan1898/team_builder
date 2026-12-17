// Display metadata only. Assessment questions and grading are supplied by the server.
export type StageId = 'BASIC' | 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED';
export type AssessmentMode = 'LEVEL' | 'PROMOTION';
export const STAGES = [
  {
    id: 'BASIC',
    name: '기초',
    subtitle: '파이썬과 첫 만남',
    concepts: '변수와 자료형 · 산술·대입 연산자',
    levelCount: '5문항',
    promotionCount: '5문항',
  },
  {
    id: 'BEGINNER',
    name: '초급',
    subtitle: '흐름을 만드는 연습',
    concepts: '관계·논리 연산자 · 조건문 · 반복문',
    levelCount: '7문항',
    promotionCount: '10문항',
  },
  {
    id: 'INTERMEDIATE',
    name: '중급',
    subtitle: '데이터를 다루는 방법',
    concepts: '컬렉션 · 문자열 · 함수·모듈',
    levelCount: '12문항',
    promotionCount: '15문항',
  },
  {
    id: 'ADVANCED',
    name: '고급',
    subtitle: '구조를 이해하고 활용하기',
    concepts: '클래스 · 파일',
    levelCount: '10~15문항',
    promotionCount: null,
  },
] as const;

export function isStageId(value: string | null): value is StageId {
  return STAGES.some((stage) => stage.id === value);
}
export const MODE_LABELS: Record<AssessmentMode, string> = {
  LEVEL: '수준평가',
  PROMOTION: '승급평가',
};
