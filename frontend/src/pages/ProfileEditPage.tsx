import { useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import StudyLayout from '../components/StudyLayout';
import RemoteNotice from '../components/RemoteNotice';
import { getMyProfile, updateMyProfile } from '../api/profileApi';
import type { UserProfile } from '../types/user';
import { useRemote } from '../hooks/useRemote';
import '../styles/ProfilePage.css';
import '../styles/ProfileEditPage.css';

function ProfileEditor({ profile }: { profile: UserProfile }) {
  const navigate = useNavigate();
  const [values, setValues] = useState(profile);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const saving = useRef(false);
  const change = (field: keyof UserProfile, value: string) =>
    setValues((current) => ({ ...current, [field]: value }));

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving.current) return;
    saving.current = true;
    setBusy(true);
    setError('');
    try {
      await updateMyProfile(values);
      navigate('/profile', { state: { profileSaved: true } });
    } catch (e) {
      setError(e instanceof Error ? e.message : '프로필 저장에 실패했습니다. 다시 시도해주세요.');
    } finally {
      saving.current = false;
      setBusy(false);
    }
  }

  return (
    <form className="profile-edit-form" onSubmit={handleSubmit} aria-busy={busy}>
      <fieldset disabled={busy} className="profile-edit-group study-card">
        <legend>
          <span className="profile-section-number">01</span> 기본 정보
        </legend>
        <div className="profile-form-grid">
          <label className="profile-field-wide" htmlFor="profile-name">
            이름
            <input
              id="profile-name"
              autoComplete="name"
              maxLength={255}
              value={values.name}
              onChange={(e) => change('name', e.target.value)}
              placeholder="사용할 이름을 입력해주세요"
            />
          </label>
          <label htmlFor="profile-university">
            대학
            <input
              id="profile-university"
              maxLength={255}
              value={values.university}
              onChange={(e) => change('university', e.target.value)}
              placeholder="예: 건국대학교 글로컬캠퍼스"
            />
          </label>
          <label htmlFor="profile-major">
            전공
            <input
              id="profile-major"
              maxLength={255}
              value={values.major}
              onChange={(e) => change('major', e.target.value)}
              placeholder="예: 컴퓨터공학과"
            />
          </label>
        </div>
      </fieldset>

      <fieldset disabled={busy} className="profile-edit-group study-card">
        <legend>
          <span className="profile-section-number">02</span> 학습 소개
        </legend>
        <p className="profile-section-description">
          배우고 싶은 주제와 본인이 공부하는 방식을 알려주세요.
        </p>
        <div className="profile-form-grid">
          <label className="profile-field-wide" htmlFor="profile-tech-stack">
            관심 주제·학습 경험
            <input
              id="profile-tech-stack"
              maxLength={255}
              value={values.techStack}
              onChange={(e) => change('techStack', e.target.value)}
              placeholder="예: 파이썬 기초를 공부하고있어요."
            />
          </label>
          <label className="profile-field-wide" htmlFor="profile-desired-role">
            선호하는 스터디 방식
            <input
              id="profile-desired-role"
              maxLength={255}
              value={values.desiredRole}
              onChange={(e) => change('desiredRole', e.target.value)}
              placeholder="예: 함께 문제를 풀고, 아는 내용은 설명하고 싶어요"
              aria-describedby="profile-role-help"
            />
          </label>
          <label className="profile-field-wide" htmlFor="profile-introduction">
            자기소개
            <textarea
              id="profile-introduction"
              maxLength={1000}
              rows={5}
              value={values.introduction}
              onChange={(e) => change('introduction', e.target.value)}
              placeholder="함께 이루고 싶은 목표나 나의 학습 스타일을 소개해주세요."
              aria-describedby="profile-introduction-count"
            />
            <span className="profile-character-count" id="profile-introduction-count">
              {values.introduction.length} / 1,000자
            </span>
          </label>
        </div>
      </fieldset>

      <fieldset disabled={busy} className="profile-edit-group study-card">
        <legend>
          <span className="profile-section-number">03</span> 원하는 스터디 조건
        </legend>
        <p className="profile-section-description">
          가능한 시간과 장소를 구체적으로 적으면 좋아요.
        </p>
        <div className="profile-form-grid">
          <label className="profile-field-wide" htmlFor="profile-availability">
            활동 가능 조건
            <input
              id="profile-availability"
              maxLength={255}
              value={values.availability}
              onChange={(e) => change('availability', e.target.value)}
              placeholder="예: 평일 저녁, 주 1회 / 충주 시내 도서관"
            />
          </label>
          <label className="profile-field-wide" htmlFor="profile-visibility">
            검색 공개 설정
            <input
              id="profile-visibility"
              maxLength={255}
              value={values.profileVisibility}
              onChange={(e) => change('profileVisibility', e.target.value)}
              placeholder="예: 공개 또는 비공개"
            />
          </label>
        </div>
      </fieldset>

      {error && (
        <p className="profile-save-error" role="alert">
          {error}
        </p>
      )}
      <div className="profile-edit-actions">
        <p className="muted">변경한 내용을 확인한 뒤 저장해주세요.</p>
        <div>
          <button type="button" disabled={busy} onClick={() => navigate('/profile')}>
            취소
          </button>
          <button className="primary" type="submit" disabled={busy}>
            {busy ? '저장 중…' : '변경사항 저장'}
          </button>
        </div>
      </div>
    </form>
  );
}

export default function ProfileEditPage() {
  const { data: profile, error, loading, retry } = useRemote(getMyProfile);
  return (
    <StudyLayout>
      <div className="profile-screen profile-edit-screen">
        <Link className="profile-breadcrumb" to="/profile">
          ← 내 프로필
        </Link>
        <div className="profile-heading">
          <p className="eyebrow">EDIT MY PROFILE</p>
          <h1>프로필 편집</h1>
          <p className="profile-description">나를 소개하는 정보를 차근차근 채워보세요.</p>
        </div>
        {loading ? (
          <div className="study-card profile-loading" role="status">
            프로필을 불러오는 중입니다.
          </div>
        ) : error ? (
          <RemoteNotice error={error} retry={retry} />
        ) : (
          profile && <ProfileEditor profile={profile} />
        )}
      </div>
    </StudyLayout>
  );
}
