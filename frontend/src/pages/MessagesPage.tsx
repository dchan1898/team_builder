import { useCallback, useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../api/apiClient';
import { getRooms, getRoom, getMessages, sendMessage } from '../api/chatApi';
import type { ChatRoom, ChatMessage } from '../api/chatApi';
import { useRemote } from '../hooks/useRemote';
import StudyLayout from '../components/StudyLayout';
import RemoteNotice from '../components/RemoteNotice';
function Conversation({ id }: { id: number }) {
  const [room, setRoom] = useState<ChatRoom | null>(null),
    [messages, setMessages] = useState<ChatMessage[]>([]),
    [draft, setDraft] = useState(''),
    [loading, setLoading] = useState(true),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(''),
    [sendError, setSendError] = useState(''),
    [denied, setDenied] = useState(false),
    [revision, setRevision] = useState(0);
  const pending = useRef<{ content: string; key: string } | null>(null),
    sending = useRef(false);
  const merge = useCallback(
    (incoming: ChatMessage[]) =>
      setMessages((current) => {
        const map = new Map(current.map((m) => [m.id, m]));
        incoming.forEach((m) => map.set(m.id, m));
        return [...map.values()].sort((a, b) => a.id - b.id);
      }),
    [],
  );
  useEffect(() => {
    let active = true,
      inFlight = false,
      stopped = false,
      cursor = 0;
    async function poll() {
      if (inFlight || stopped) return;
      inFlight = true;
      try {
        const info = await getRoom(id);
        if (!active) return;
        setRoom(info);
        let more = true;
        while (more && active) {
          const page = await getMessages(id, cursor);
          if (!active) return;
          merge(page.items);
          cursor = page.nextCursor;
          more = page.hasMore;
        }
        if (active) setError('');
      } catch (e) {
        if (!active) return;
        if (e instanceof ApiError && (e.status === 401 || e.status === 403 || e.status === 404)) {
          stopped = true;
          setDenied(true);
          setMessages([]);
          setRoom(null);
        }
        setError(e instanceof Error ? e.message : '대화를 불러오지 못했습니다.');
      } finally {
        inFlight = false;
        if (active) setLoading(false);
      }
    }
    void poll();
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible') void poll();
    }, 3000);
    return () => {
      active = false;
      window.clearInterval(timer);
    };
  }, [id, merge, revision]);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const content = draft.trim();
    if (!content || sending.current || !room?.canSend || denied) return;
    sending.current = true;
    setBusy(true);
    setSendError('');
    if (pending.current?.content !== content)
      pending.current = { content, key: crypto.randomUUID() };
    try {
      const result = await sendMessage(id, content, pending.current.key);
      merge([result]);
      pending.current = null;
      setDraft('');
    } catch (e) {
      setSendError(
        e instanceof Error
          ? e.message
          : '전송에 실패했습니다. 다시 전송해도 같은 메시지는 중복 저장하지 않습니다.',
      );
    } finally {
      sending.current = false;
      setBusy(false);
    }
  }
  return (
    <section className="study-card chat-conversation" aria-label="1대1 문의 대화">
      {loading ? <p role="status">대화를 불러오는 중입니다.</p> : null}
      {error && (
        <div className="notice" role="alert">
          <p>{error}</p>
          {!busy && (
            <button
              onClick={() => {
                setError('');
                setDenied(false);
                setLoading(true);
                setRevision((n) => n + 1);
              }}
            >
              다시 불러오기
            </button>
          )}
          <Link to="/login">로그인 확인</Link>
        </div>
      )}
      {room && (
        <>
          <h2>{room.postTitle}</h2>
          <p className="muted">상대방 {room.counterpart}</p>
          <Link to={`/post/${room.postId}`}>모집글 보기 →</Link>
          <p className="muted">
            대화는 두 당사자만 볼 수 있습니다. 문의만으로 참가가 확정되지는 않습니다.
          </p>
          <div className="chat-log" aria-label="메시지 내역">
            {messages.length === 0 && !loading ? (
              <p>아직 메시지가 없습니다. 학습 범위·일정·준비물을 물어보세요.</p>
            ) : (
              messages.map((m) => (
                <article className={`chat-message ${m.mine ? 'chat-mine' : ''}`} key={m.id}>
                  <p className="muted">
                    {m.mine ? '나' : '상대방'} · {new Date(m.createdAt).toLocaleString('ko-KR')}
                  </p>
                  <p className="preserve">{m.content}</p>
                </article>
              ))
            )}
          </div>
          <p className="muted" role="status">
            메시지는 약 3초마다 갱신됩니다.
          </p>
          {!room.canSend && <p className="notice">모임이 시작되어 이전 대화만 볼 수 있습니다.</p>}
          {sendError && (
            <p className="notice" role="alert">
              {sendError}
            </p>
          )}
          <form onSubmit={submit}>
            <label htmlFor="chat-draft">
              메시지
              <textarea
                id="chat-draft"
                maxLength={2000}
                disabled={busy || !room.canSend || denied}
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder="학습 조건에 대해 질문해보세요."
              />
            </label>
            <div className="actions">
              <span className="muted">{draft.length}/2000자</span>
              <button
                className="primary"
                type="submit"
                disabled={busy || !draft.trim() || !room.canSend || denied}
              >
                {busy ? '전송 중…' : '전송'}
              </button>
            </div>
          </form>
        </>
      )}
    </section>
  );
}
export default function MessagesPage() {
  const { roomId } = useParams();
  const id = Number(roomId);
  const { data: rooms, error, loading, retry } = useRemote(getRooms);
  const valid = Number.isSafeInteger(id) && id > 0;
  return (
    <StudyLayout>
      <p className="eyebrow">ASK BEFORE JOINING</p>
      <h1>1:1 문의</h1>
      <p>모집글 작성자와 학습 수준·장소·일정을 확인하세요.</p>
      <div className="chat-layout">
        <aside className="study-card">
          <h2>내 대화</h2>
          <button onClick={retry}>목록 새로고침</button>
          {loading ? (
            <p role="status">대화 목록 조회 중…</p>
          ) : error ? (
            <RemoteNotice error={error} retry={retry} />
          ) : !rooms?.length ? (
            <p>모집글의 ‘작성자에게 질문하기’에서 대화를 시작하세요.</p>
          ) : (
            rooms.map((r) => (
              <Link
                className={`chat-room-link ${r.id === id ? 'chat-selected' : ''}`}
                key={r.id}
                to={`/messages/${r.id}`}
              >
                <strong>{r.postTitle}</strong>
                <span>{r.counterpart}</span>
                {!r.canSend && <span>조회 전용</span>}
              </Link>
            ))
          )}
        </aside>
        {roomId ? (
          valid ? (
            <Conversation key={id} id={id} />
          ) : (
            <p role="alert">잘못된 대화 주소입니다.</p>
          )
        ) : (
          <div className="notice">
            대화를 선택해주세요. 개설자는 이곳에서 받은 문의를 확인할 수 있습니다.
          </div>
        )}
      </div>
    </StudyLayout>
  );
}
