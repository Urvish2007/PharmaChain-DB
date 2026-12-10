import axios from 'axios';

/**
 * VITE_API_URL may be:
 *   - empty                         -> local backend on http://localhost:8081
 *   - a full URL                    -> used as-is (e.g. http://localhost:8081)
 *   - a bare host (Render gives this) -> https:// is added (e.g. pharmachain-backend.onrender.com)
 * "/api/v1" is appended exactly once either way.
 */
function resolveBaseUrl(raw: string | undefined): string {
  let url = (raw ?? '').trim() || 'http://localhost:8081';
  if (!/^https?:\/\//i.test(url)) {
    url = `https://${url}`;
  }
  url = url.replace(/\/+$/, '');
  return url.endsWith('/api/v1') ? url : `${url}/api/v1`;
}

const api = axios.create({
  baseURL: resolveBaseUrl(import.meta.env.VITE_API_URL),
  headers: {
    'Content-Type': 'application/json',
  },
});

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

/**
 * An expired or invalid JWT comes back as 401. Clear the stale session and send the user to
 * the login page instead of leaving every dashboard silently empty. The login call itself and
 * the public tracking page are excluded (a 401 there is a normal "wrong password" answer).
 */
api.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error?.response?.status;
    const url: string = error?.config?.url ?? '';
    const isLoginCall = url.includes('/auth/login');
    const isPublicCall = url.includes('/public/');
    if (status === 401 && !isLoginCall && !isPublicCall) {
      localStorage.removeItem('token');
      localStorage.removeItem('role');
      localStorage.removeItem('username');
      if (window.location.pathname !== '/login') {
        window.location.assign('/login');
      }
    }
    return Promise.reject(error);
  },
);

export default api;
