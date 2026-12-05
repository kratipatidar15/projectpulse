import axios from 'axios';

export function resolveApiOrigin() {
  const configured = import.meta.env.VITE_API_BASE_URL;
  if (!configured || !configured.trim()) {
    return ''; // Same-origin / Vite dev proxy
  }
  return configured.trim().replace(/\/api\/?$/, '').replace(/\/+$/, '');
}

export function getWebSocketUrl(projectId, token) {
  const apiOrigin = resolveApiOrigin();
  const encodedToken = encodeURIComponent(token || '');
  if (apiOrigin) {
    const wsOrigin = apiOrigin.replace(/^http:/i, 'ws:').replace(/^https:/i, 'wss:');
    return `${wsOrigin}/ws/chat/${projectId}?token=${encodedToken}`;
  }
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
  return `${protocol}//${window.location.host}/ws/chat/${projectId}?token=${encodedToken}`;
}

const api = axios.create({
  baseURL: resolveApiOrigin(),
  headers: {
    'Content-Type': 'application/json',
  },
});

// Request interceptor to attach JWT Bearer token
api.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('projectpulse_token');
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

// Response interceptor to handle 401 Unauthorized
api.interceptors.response.use(
  (response) => response.data,
  (error) => {
    if (error.response && error.response.status === 401) {
      const currentPath = window.location.pathname;
      if (currentPath !== '/login' && currentPath !== '/register') {
        localStorage.removeItem('projectpulse_token');
        localStorage.removeItem('projectpulse_user');
        window.location.href = '/login?expired=true';
      }
    }
    const message = error.response?.data?.message || error.message || 'An unexpected error occurred';
    return Promise.reject(new Error(message));
  }
);

export default api;
