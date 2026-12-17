import { Link } from 'react-router-dom';

export default function StudyBrand() {
  return (
    <Link className="study-brand" to="/main">
      <svg className="study-brand-icon" viewBox="0 0 32 32" fill="none" aria-hidden="true">
        <path
          d="M7 9.5c3-1.2 6-1 9 1v14c-3-2-6-2.2-9-1V9.5Zm18 0c-3-1.2-6-1-9 1v14c3-2 6-2.2 9-1V9.5Z"
          stroke="currentColor"
          strokeWidth="1.6"
          strokeLinejoin="round"
        />
      </svg>
      <span className="study-brand-copy">
        충주 같이공부<span>대학 간 스터디</span>
      </span>
    </Link>
  );
}
