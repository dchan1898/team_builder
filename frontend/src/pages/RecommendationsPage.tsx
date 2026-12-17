import { useLocation, useNavigate } from 'react-router-dom';
import StudyLayout from '../components/StudyLayout';
import RecommendationPanel from '../components/RecommendationPanel';
export default function RecommendationsPage() {
  const navigate = useNavigate();
  const location = useLocation();
  return (
    <StudyLayout>
      <div className="study-title">
        <div>
          <p className="eyebrow">FIND YOUR NEXT STUDY</p>
          <h1>함께 배울 스터디 추천</h1>
        </div>
        <button
          type="button"
          className="primary"
          onClick={() => (location.key === 'default' ? navigate('/diagnosis') : navigate(-1))}
        >
          ← 뒤로가기
        </button>
      </div>
      <p>수준·주제·멘토 추천 이유를 확인하고 목표·일정을 직접 비교한 뒤 참가 신청하세요.</p>
      <RecommendationPanel />
    </StudyLayout>
  );
}
