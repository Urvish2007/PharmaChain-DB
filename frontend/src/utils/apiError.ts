import axios from 'axios';

/** HTTP status of a failed API call, if there was a response at all. */
export function apiErrorStatus(err: unknown): number | undefined {
  return axios.isAxiosError(err) ? err.response?.status : undefined;
}

/** True when the backend could not be reached (server down, wrong URL, CORS blocked). */
export function isNetworkError(err: unknown): boolean {
  return axios.isAxiosError(err) && err.code === 'ERR_NETWORK';
}

/**
 * Best human-readable message for a failed call: the backend's ApiError.message when present,
 * otherwise the given fallback.
 */
export function apiErrorMessage(err: unknown, fallback: string): string {
  if (axios.isAxiosError(err)) {
    const data = err.response?.data as { message?: string; error?: string } | undefined;
    if (data?.message) return data.message;
    if (data?.error) return data.error;
  }
  return fallback;
}
