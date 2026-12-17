/** Translate server-generated explanations for display without changing API data. */
export function formatLearningDescription(description: string): string {
  return description
    .replaceAll('BKT 학습 확률 P(L)', '학습 이해도')
    .replaceAll('평균 P(L) 차이', '나와 모임의 평균 학습 이해도 차이')
    .replaceAll('최고 P(L)', '모임에서 가장 높은 학습 이해도')
    .replaceAll('총 P(L) 변화 횟수', '모임의 학습 이해도 변화 횟수')
    .replaceAll('P(L)', '학습 이해도')
    .replaceAll('BKT', '학습 상태 분석')
    .replaceAll('숙련 확률', '학습 이해도')
    .replaceAll('확률', '학습 이해도');
}
