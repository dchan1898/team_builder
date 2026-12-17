import type { ReactNode } from 'react';
import { Link, useLocation } from 'react-router-dom';
import StudyLayout from '../components/StudyLayout';
import RemoteNotice from '../components/RemoteNotice';
import { getMyProfile } from '../api/profileApi';
import { useRemote } from '../hooks/useRemote';
import '../styles/ProfilePage.css';

function ProfileDetail({ label, value }: { label: string; value: string }) {
  return (
    <div className="profile-detail">
      <dt>{label}</dt>
      <dd className={value.trim() ? '' : 'profile-empty'}>
        {value.trim() ? value : '아직 작성하지 않았어요.'}
      </dd>
    </div>
  );
}

function ProfileSection({
  number,
  title,
  children,
}: {
  number: string;
  title: string;
  children: ReactNode;
}) {
  return (
    <section className="study-card profile-section">
      <div className="profile-section-heading">
        <span className="profile-section-number">{number}</span>
        <h2>{title}</h2>
      </div>
      <dl className="profile-details">{children}</dl>
    </section>
  );
}

export default function ProfilePage() {
  const { data: profile, error, loading, retry } = useRemote(getMyProfile);
  const location = useLocation();

  return (
    <StudyLayout>
      <div className="profile-screen">
        <div className="study-title profile-heading">
          <div>
            <p className="eyebrow">MY STUDY PROFILE</p>
            <h1>내 프로필</h1>
            <p className="profile-description">
              함께 공부할 동료에게 나의 관심사와 학습 경험을 소개해보세요.
            </p>
          </div>
          {profile && !loading && !error && (
            <Link className="primary" to="/profile/edit">
              프로필 편집
            </Link>
          )}
        </div>

        {location.state?.profileSaved && (
          <p className="profile-feedback" role="status">
            프로필을 저장했습니다.
          </p>
        )}
        {loading ? (
          <div className="study-card profile-loading" role="status">
            프로필을 불러오는 중입니다.
          </div>
        ) : error ? (
          <RemoteNotice error={error} retry={retry} />
        ) : (
          profile && (
            <div className="profile-layout">
              <aside className="study-card profile-summary" aria-label="기본 정보">
                <div className="profile-avatar" aria-hidden="true">
                  {Array.from(profile.name.trim())[0] || '나'}
                </div>
                <h2>{profile.name.trim() || '이름을 소개해주세요'}</h2>
                <dl className="profile-basics">
                  <ProfileDetail label="대학" value={profile.university} />
                  <ProfileDetail label="전공" value={profile.major} />
                </dl>
              </aside>
              <div className="profile-content">
                <ProfileSection number="01" title="학습 소개">
                  <ProfileDetail label="관심 주제·학습 경험" value={profile.techStack} />
                  <ProfileDetail label="선호하는 스터디 방식" value={profile.desiredRole} />
                  <ProfileDetail label="자기소개" value={profile.introduction} />
                </ProfileSection>
                <ProfileSection number="02" title="원하는 스터디 조건">
                  <ProfileDetail label="활동 가능 조건" value={profile.availability} />
                  <ProfileDetail label="검색 공개 설정" value={profile.profileVisibility} />
                </ProfileSection>
              </div>
            </div>
          )
        )}
        <div className="profile-back">
          <Link to="/main">← 스터디 찾기로 돌아가기</Link>
        </div>
      </div>
    </StudyLayout>
  );
}
