import { Link } from 'react-router-dom';
import { ApiError } from '../api/apiClient';
import { LearningUnavailable } from '../api/learningApi';
export default function RemoteNotice({ error, retry }: { error: Error; retry: () => void }) {
  return (
    <div className="notice" role={error instanceof LearningUnavailable ? 'status' : 'alert'}>
      <p>
        {error instanceof ApiError && error.status === 401
          ? '로그인 후 확인할 수 있습니다.'
          : error.message}
      </p>
      {error instanceof ApiError && error.status === 401 ? (
        <Link to="/login">로그인</Link>
      ) : (
        <button type="button" onClick={retry}>
          다시 확인
        </button>
      )}
    </div>
  );
}
