import type { MarketOverviewResponse } from '@/types/macro'

export type Cadence = '일간' | '주간' | '월간'

/** "+0bp (1D)" → { change: "+0bp", period: "1D" } */
export function splitChangeLabel(label: string): { change: string; period: string } {
  const m = label.match(/^(.*?)\s*\(([^()]+)\)$/)
  return m ? { change: m[1], period: m[2] } : { change: label, period: '' }
}

export function cadenceOf(changeLabel: string): Cadence {
  const { period } = splitChangeLabel(changeLabel)
  if (period.startsWith('주간')) return '주간'
  return period === '월간' || period.endsWith('월 대비') ? '월간' : '일간'
}

/** 중간 관측이 빠져 직전 값이 아닌 날짜와 비교했을 때만 "9월 대비" 같은 비교 대상을 돌려줍니다. */
export function skippedComparison(changeLabel: string): string {
  const { period } = splitChangeLabel(changeLabel)
  return period.endsWith('대비') ? period.replace(/^주간, /, '') : ''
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
  cachedCount: number
}

/** ISO 시각 문자열을 KST "12/23 09:30 수집" 형식으로 바꿉니다. */
export function formatFetchedAt(iso?: string | null): string {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  const fmt = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Asia/Seoul',
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  })
  const map = Object.fromEntries(fmt.formatToParts(d).map((p) => [p.type, p.value]))
  return `${map.month}/${map.day} ${map.hour}:${map.minute} 수집`
}

/** 화면에 쓰인 모든 지표의 기준일을 발표 주기별 범위로 요약합니다. */
export function summarizeAsOf(overview: MarketOverviewResponse): AsOfSummary {
  const dates: Record<Cadence, Set<string>> = { 일간: new Set(), 주간: new Set(), 월간: new Set() }
  const samples = new Set<string>()
  const cachedKeys = new Set<string>()
  const add = (key: string, asOf: string | null | undefined, cadence: Cadence, cached?: boolean) => {
    if (asOf) dates[cadence].add(asOf)
    else if (asOf === null) samples.add(key)
    if (cached) cachedKeys.add(key)
  }

  const { simulator } = overview
  for (const i of [
    ...overview.coreIndicators,
    ...overview.auxiliaryIndicators,
    ...overview.globalIndices,
    ...overview.macroFxCommodities,
  ]) {
    add(i.key, i.asOfDate, cadenceOf(i.changeLabel), i.cached)
    if (i.detail) add(i.detail.key, i.detail.asOfDate, cadenceOf(i.detail.changeLabel))
  }
  for (const i of [...(simulator?.drivers ?? []), ...(simulator?.reactions ?? [])]) {
    add(i.indicatorKey, i.asOfDate, cadenceOf(i.changeLabel), i.cached)
  }
  for (const t of simulator?.themes ?? []) add(t.ticker, t.asOfDate, '일간', t.cached)

  const parts = (Object.keys(dates) as Cadence[]).flatMap((cadence) => {
    const sorted = [...dates[cadence]].sort()
    if (!sorted.length) return []
    const first = shortDate(sorted[0], cadence)
    const last = shortDate(sorted[sorted.length - 1], cadence)
    return [`${cadence} ${first === last ? last : `${first}~${last}`}`]
  })
  return { parts, sampleCount: samples.size, cachedCount: cachedKeys.size }
}

/** 예: "기준일 일간 12/18~12/22 · 캐시 2개 · 샘플 1개". 표시할 내용이 없으면 빈 문자열 */
export function formatAsOfSummary({ parts, sampleCount, cachedCount }: AsOfSummary): string {
  const items = [
    ...parts,
    ...(cachedCount ? [`캐시 유지 ${cachedCount}개`] : []),
    ...(sampleCount ? [`미수집 ${sampleCount}개`] : []),
  ]
  return items.length ? `기준일 ${items.join(' · ')}` : ''
}
