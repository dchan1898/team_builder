import StudyBrand from './StudyBrand';
import { useEffect, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { NavLink, useLocation, useNavigate } from 'react-router-dom';
import { USE_MOCK_API } from '../api/apiMode';
import { hasAuthenticatedSession, logout } from '../api/authApi';
import '../styles/Study.css';

type SessionStatus = 'checking' | 'authenticated' | 'guest' | 'error';

export default function StudyLayout({ children }: { children: ReactNode }) {
  const location = useLocation();
  const navigate = useNavigate();
  const loggingOutRef = useRef(false);
  const sessionEpoch = useRef(0);
  const [loggingOut, setLoggingOut] = useState(false);
  const [logoutError, setLogoutError] = useState('');

  async function handleLogout() {
    if (loggingOutRef.current) return;
    loggingOutRef.current = true;
    sessionEpoch.current += 1;
    setLoggingOut(true);
    setLogoutError('');
    try {
      await logout();
      setStatus('guest');
      navigate('/main', { replace: true });
    } catch (error) {
      setLogoutError(
        error instanceof Error ? error.message : '로그아웃하지 못했습니다. 다시 시도해주세요.',
      );
    } finally {
      loggingOutRef.current = false;
      setLoggingOut(false);
    }
  }
  const [status, setStatus] = useState<SessionStatus>('checking');
  useEffect(() => {
    let active = true;
    let generation = 0;
    async function checkSession() {
      if (loggingOutRef.current) return;
      const epoch = sessionEpoch.current;
      const current = ++generation;
      try {
        const loggedIn = await hasAuthenticatedSession();
        if (active && current === generation && epoch === sessionEpoch.current)
          setStatus(loggedIn ? 'authenticated' : 'guest');
      } catch {
        if (active && current === generation && epoch === sessionEpoch.current) setStatus('error');
      }
    }
    void checkSession();
    window.addEventListener('focus', checkSession);
    return () => {
      active = false;
      window.removeEventListener('focus', checkSession);
    };
  }, [location.pathname]);

  return (
    <div className="study-app">
      <header className="study-header">
        <StudyBrand />
        <nav aria-label="주요 메뉴">
          <NavLink to="/main">스터디 찾기</NavLink>
          <NavLink to="/diagnosis">학습진단</NavLink>
          <NavLink to="/studies/me">내 모임</NavLink>
          <NavLink to="/messages">1:1 문의</NavLink>
          {status === 'authenticated' ? (
            <>
              <NavLink to="/profile">내 프로필</NavLink>
              <button
                className="study-logout"
                type="button"
                disabled={loggingOut}
                onClick={handleLogout}
              >
                {loggingOut ? '로그아웃 중…' : '로그아웃'}
              </button>
            </>
          ) : status === 'checking' ? (
            <span className="study-session-status" role="status">
              로그인 확인 중…
            </span>
          ) : (
            <>
              <NavLink className="study-account-link" to="/login">
                로그인
              </NavLink>
              <NavLink className="study-account-link" to="/signup">
                회원가입
              </NavLink>
            </>
          )}
        </nav>
      </header>
      <div className="study-context">
        건국대학교 글로컬캠퍼스 · 한국교통대학교 충주캠퍼스
        {USE_MOCK_API && <strong> · 모의 데이터 모드</strong>}
        {logoutError && <p role="alert">{logoutError}</p>}
        {status === 'error' && (
          <p role="status">로그인 상태를 확인하지 못했습니다. 연결을 확인한 뒤 새로고침해주세요.</p>
        )}
      </div>
      <main className="study-main">{children}</main>
      <footer className="study-footer">작은 목표로 시작하는 오프라인 공동 학습</footer>
    </div>
  );
}
