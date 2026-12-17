import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../api/apiClient';
import { login } from '../api/authApi';
import AuthLayout from '../components/AuthLayout';

export default function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const notice = location.state?.authNotice;

  async function handleLogin(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (busy) return;
    setError('');
    setBusy(true);
    try {
      await login({ email: email.trim(), password });
      navigate('/main');
    } catch (e) {
      if (
        e instanceof ApiError &&
        e.status === 403 &&
        e.message === '이메일 인증을 먼저 완료해주세요.'
      ) {
        navigate('/email-verification');
        return;
      }
      setError(e instanceof Error ? e.message : '로그인에 실패했습니다. 다시 시도해주세요.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthLayout
      eyebrow="WELCOME BACK"
      title="다시 만나 반가워요"
      description="계정에 로그인하고 함께 공부할 모임을 찾아보세요."
    >
      {typeof notice === 'string' && (
        <p className="auth-notice" role="status">
          {notice}
        </p>
      )}
      <form className="auth-form" onSubmit={handleLogin} aria-busy={busy}>
        <fieldset disabled={busy}>
          <label htmlFor="login-email">이메일</label>
          <input
            id="login-email"
            name="email"
            type="email"
            autoComplete="username"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="가입한 이메일 주소"
          />
          <label htmlFor="login-password">비밀번호</label>
          <input
            id="login-password"
            name="password"
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="비밀번호를 입력하세요"
          />
          {error && (
            <p className="auth-error" role="alert">
              {error}
            </p>
          )}
          <button className="primary auth-submit" type="submit">
            {busy ? '로그인 중…' : '로그인'}
          </button>
        </fieldset>
      </form>
      <p className="auth-bottom">
        아직 계정이 없나요? <Link to="/signup">회원가입</Link>
      </p>
    </AuthLayout>
  );
}
