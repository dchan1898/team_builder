import { apiRequest } from './apiClient';
import { USE_MOCK_API } from './apiMode';
export interface ChatRoom {
  id: number;
  postId: number;
  postTitle: string;
  counterpart: string;
  canSend: boolean;
  updatedAt: string;
}
export interface ChatMessage {
  id: number;
  content: string;
  mine: boolean;
  clientMessageId: string;
  createdAt: string;
}
export interface MessagePage {
  items: ChatMessage[];
  nextCursor: number;
  hasMore: boolean;
}
function server() {
  if (USE_MOCK_API) throw new Error('1:1 문의는 실제 서버 연결 모드에서 이용할 수 있습니다.');
}
export async function openChat(postId: number) {
  server();
  return apiRequest<ChatRoom>(`/api/posts/${postId}/chat-room`, { method: 'POST' });
}
export async function getRooms() {
  server();
  return apiRequest<ChatRoom[]>('/api/chat-rooms');
}
export async function getRoom(id: number) {
  server();
  return apiRequest<ChatRoom>(`/api/chat-rooms/${id}`);
}
export async function getMessages(id: number, afterId = 0) {
  server();
  return apiRequest<MessagePage>(`/api/chat-rooms/${id}/messages?afterId=${afterId}`);
}
export async function sendMessage(id: number, content: string, clientMessageId: string) {
  server();
  return apiRequest<ChatMessage>(`/api/chat-rooms/${id}/messages`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ content, clientMessageId }),
  });
}
