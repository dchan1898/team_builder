import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { resendVerificationCode, verifyEmail } from '../api/authApi';
import { USE_MOCK_API } from '../api/apiMode';
import AuthLayout from '../components/AuthLayout';

export default function EmailVerificationPage() {
  const navigate = useNavigate();
  const [remaining, setRemaining] = useState(0);
  useEffect(() => {
    if (remaining <= 0) return;
    const timeout = window.setTimeout(() => setRemaining(remaining - 1), 1000);
    return () => window.clearTimeout(timeout);
  }, [remaining]);
  const [code, setCode] = useState('');
  const [pending, setPending] = useState<'verify' | 'resend' | null>(null);
  const [error, setError] = useState('');
  const [status, setStatus] = useState('');

  async function handleVerify(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (pending) return;
    setError('');
    setStatus('');
    if (!/^[0-9]{6}$/.test(code.trim())) {
      setError('인증 코드는 숫자 6자리로 입력해주세요.');
      return;
    }
    setPending('verify');
    try {
      await verifyEmail({ code: code.trim() });
      navigate('/login', {
        state: {
          authNotice: USE_MOCK_API
            ? '모의 이메일 인증이 완료되었습니다. 가입한 계정으로 로그인해주세요.'
            : '이메일 인증이 완료되었습니다. 로그인해주세요.',
        },
      });
    } catch (e) {
      setError(e instanceof Error ? e.message : '인증에 실패했습니다. 코드를 확인해주세요.');
    } finally {
      setPending(null);
    }
  }
  async function handleResend() {
    if (pending || remaining > 0) return;
    setError('');
    setStatus('');
    setPending('resend');
    try {
      await resendVerificationCode();
      setRemaining(60);
      setCode('');
      setStatus(
        USE_MOCK_API
          ? '모의 재전송 요청이 처리되었습니다. 실제 메일은 발송되지 않습니다.'
          : '인증 코드 재전송 요청이 처리되었습니다. 메일함을 확인해주세요.',
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : '재전송에 실패했습니다. 다시 시도해주세요.');
    } finally {
      setPending(null);
    }
  }
  return (
    <AuthLayout
      eyebrow="VERIFY YOUR EMAIL"
      title="이메일을 확인해주세요"
      description={
        USE_MOCK_API
          ? '모의 가입에서 사용하는 인증 코드를 입력하세요.'
          : '인증 메일을 받은 경우 전달된 코드를 입력하세요.'
      }
    >
      {!USE_MOCK_API && (
        <p className="auth-notice">
          코드는 5분간 유효하며 오입력은 최대 5회까지 가능합니다. 재전송은 발급 후 60초가 지나야
          가능합니다.
        </p>
      )}
      <form className="auth-form" onSubmit={handleVerify} aria-busy={pending !== null}>
        <fieldset disabled={pending !== null}>
          <label htmlFor="verification-code">인증 코드</label>
          <input
            id="verification-code"
            name="code"
            type="text"
            inputMode="numeric"
            maxLength={6}
            pattern="[0-9]{6}"
            autoComplete="one-time-code"
            required
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="인증 코드 입력"
          />
          {error && (
            <p className="auth-error" role="alert">
              {error}
            </p>
          )}
          {status && (
            <p className="auth-notice" role="status">
              {status}
            </p>
          )}
          <button className="primary auth-submit" type="submit">
            {pending === 'verify' ? '인증 확인 중…' : '인증 확인'}
          </button>
          <button
            className="auth-submit"
            type="button"
            disabled={remaining > 0}
            onClick={handleResend}
          >
            {pending === 'resend'
              ? '재전송 요청 중…'
              : remaining > 0
                ? `${remaining}초 후 재전송`
                : '인증 코드 재전송'}
          </button>
        </fieldset>
      </form>
      <p className="auth-bottom">
        다른 이메일로 시작하려면 <Link to="/signup">회원가입으로 돌아가기</Link>
      </p>
      <p className="auth-bottom">
        <Link to="/login">로그인으로 돌아가기</Link>
      </p>
    </AuthLayout>
  );
}
