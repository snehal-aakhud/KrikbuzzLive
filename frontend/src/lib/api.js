import axios from 'axios';

function normalizeApiBaseUrl(raw) {
  if (!raw) return '';
  return raw.trim().replace(/\/+$/, '');
}

function normalizeWsBaseUrl(rawWs, rawApi) {
  const ws = rawWs ? rawWs.trim().replace(/\/+$/, '') : '';
  if (ws) {
    return ws.replace(/^https:\/\//i, 'wss://').replace(/^http:\/\//i, 'ws://');
  }
  const apiBase = normalizeApiBaseUrl(rawApi);
  if (apiBase) {
    return apiBase.replace(/^https:\/\//i, 'wss://').replace(/^http:\/\//i, 'ws://');
  }
  return `${window.location.protocol === 'https:' ? 'wss' : 'ws'}://${window.location.host}`;
}

export const API_BASE_URL = normalizeApiBaseUrl(import.meta.env.VITE_API_BASE_URL);

export const WS_BASE_URL = normalizeWsBaseUrl(
  import.meta.env.VITE_WS_BASE_URL,
  import.meta.env.VITE_API_BASE_URL
);

const TOKEN_KEY = 'krikbuzz_jwt_token';
const USER_KEY = 'krikbuzz_user';

export function getStoredToken() {
  return localStorage.getItem(TOKEN_KEY);
}

export function getStoredUser() {
  try {
    const raw = localStorage.getItem(USER_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function saveAuth(token, user) {
  localStorage.setItem(TOKEN_KEY, token);
  localStorage.setItem(USER_KEY, JSON.stringify(user));
}

export function clearAuth() {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
}

export const api = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 15000,
});

api.interceptors.request.use((config) => {
  const token = getStoredToken();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

export function extractErrorMessage(err, fallback = 'Something went wrong. Please try again.') {
  if (err?.response?.data?.message) return err.response.data.message;
  if (err?.response?.data?.error) return err.response.data.error;
  if (err?.message) return err.message;
  return fallback;
}
