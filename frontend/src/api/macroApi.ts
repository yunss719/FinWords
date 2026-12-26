import { staticHistoryPath } from '@/lib/staticPaths'
import type { LeadingResponse } from '@/types/leading'
import type { HistoryResponse, MarketOverviewResponse } from '@/types/macro'

const API_BASE = '/api/macro'
export const isStaticMode = import.meta.env.VITE_STATIC_MODE === 'true'

export async function fetchOverview(): Promise<MarketOverviewResponse> {
  const url = isStaticMode ? '/data/overview.json' : `${API_BASE}/overview`
  const res = await fetch(url)
  if (!res.ok) {
    throw new Error(`Overview API error: ${res.status}`)
  }
  return res.json() as Promise<MarketOverviewResponse>
}

export async function refreshOverview(): Promise<MarketOverviewResponse> {
  if (isStaticMode) {
    throw new Error('정적 배포 모드에서는 수동 새로고침 대신 정기 배포로 갱신됩니다.')
  }
  const res = await fetch(`${API_BASE}/refresh`, { method: 'POST' })
  if (!res.ok) {
    throw new Error(`Refresh API error: ${res.status}`)
  }
  return res.json() as Promise<MarketOverviewResponse>
}

export async function fetchHistory(
  key: string,
  range: string,
  signal?: AbortSignal
): Promise<HistoryResponse> {
  const url = isStaticMode
    ? staticHistoryPath(key, range)
    : `${API_BASE}/history?${new URLSearchParams({ key, range }).toString()}`
  const res = await fetch(url, { signal })
  if (!res.ok) {
    throw new Error(`History API error: ${res.status}`)
  }
  return res.json() as Promise<HistoryResponse>
}

export async function fetchLeading(signal?: AbortSignal): Promise<LeadingResponse> {
  const url = isStaticMode ? '/data/leading.json' : `${API_BASE}/leading`
  const res = await fetch(url, { signal })
  if (!res.ok) {
    throw new Error(`Leading API error: ${res.status}`)
  }
  return res.json() as Promise<LeadingResponse>
}
