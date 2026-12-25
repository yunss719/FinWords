import type { HistoryResponse, MarketOverviewResponse } from '@/types/macro'

const API_BASE = '/api/macro'

export async function fetchOverview(): Promise<MarketOverviewResponse> {
  const res = await fetch(`${API_BASE}/overview`)
  if (!res.ok) {
    throw new Error(`Overview API error: ${res.status}`)
  }
  return res.json() as Promise<MarketOverviewResponse>
}

export async function refreshOverview(): Promise<MarketOverviewResponse> {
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
  const params = new URLSearchParams({ key, range })
  const res = await fetch(`${API_BASE}/history?${params.toString()}`, { signal })
  if (!res.ok) {
    throw new Error(`History API error: ${res.status}`)
  }
  return res.json() as Promise<HistoryResponse>
}
