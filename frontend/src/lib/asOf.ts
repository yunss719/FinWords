import type { MarketOverviewResponse } from '@/types/macro'

export type Cadence = '일간' | '주간' | '월간'

/** "+0bp (1D)" → { change: "+0bp", period: "1D" } */
export function splitChangeLabel(label: string): { change: string; period: string } {
  const m = label.match(/^(.*?)\s*\(([^()]+)\)$/)
  return m ? { change: m[1], period: m[2] } : { change: label, period: '' }
}

export function cadenceOf(changeLabel: string): Cadence {
  const { period } = splitChangeLabel(changeLabel)
  return period === '주간' || period === '월간' ? period : '일간'
}

/** 일간·주간은 "12/19", 월간은 "11월". 올해가 아니면 연도를 붙입니다. */
function shortDate(iso: string, cadence: Cadence): string {
  const [y, m, d] = iso.split('-').map(Number)
  const year = y === new Date().getFullYear() ? '' : String(y % 100).padStart(2, '0')
  if (cadence === '월간') return `${year && `${year}년 `}${m}월`
  return `${year && `${year}/`}${m}/${d}`
}

export function formatAsOf(iso: string, cadence: Cadence): string {
  return `${shortDate(iso, cadence)}${cadence === '주간' ? ' 주간' : ''} 기준`
}

export interface AsOfSummary {
  /** 예: ["일간 12/18~12/22", "주간 12/11~12/12", "월간 10월~11월"] */
  parts: string[]
  sampleCount: number
}

/** 화면에 쓰인 모든 지표의 기준일을 발표 주기별 범위로 요약합니다. */
export function summarizeAsOf(overview: MarketOverviewResponse): AsOfSummary {
  const dates: Record<Cadence, Set<string>> = { 일간: new Set(), 주간: new Set(), 월간: new Set() }
  const samples = new Set<string>()
  const add = (key: string, asOf: string | null | undefined, cadence: Cadence) => {
    if (asOf) dates[cadence].add(asOf)
    else if (asOf === null) samples.add(key)
  }

  const { simulator } = overview
  for (const i of [
    ...overview.coreIndicators,
    ...overview.riskSignals,
    ...overview.globalIndices,
    ...overview.macroFxCommodities,
  ]) {
    add(i.key, i.asOfDate, cadenceOf(i.changeLabel))
  }
  for (const i of [...(simulator?.drivers ?? []), ...(simulator?.reactions ?? [])]) {
    add(i.indicatorKey, i.asOfDate, cadenceOf(i.changeLabel))
  }
  for (const t of simulator?.themes ?? []) add(t.ticker, t.asOfDate, '일간')

  const parts = (Object.keys(dates) as Cadence[]).flatMap((cadence) => {
    const sorted = [...dates[cadence]].sort()
    if (!sorted.length) return []
    const first = shortDate(sorted[0], cadence)
    const last = shortDate(sorted[sorted.length - 1], cadence)
    return [`${cadence} ${first === last ? last : `${first}~${last}`}`]
  })
  return { parts, sampleCount: samples.size }
}

/** 예: "기준일 일간 12/18~12/22 · 월간 10월~11월 · 샘플 1개". 표시할 내용이 없으면 빈 문자열 */
export function formatAsOfSummary({ parts, sampleCount }: AsOfSummary): string {
  const items = [...parts, ...(sampleCount ? [`샘플 ${sampleCount}개`] : [])]
  return items.length ? `기준일 ${items.join(' · ')}` : ''
}
