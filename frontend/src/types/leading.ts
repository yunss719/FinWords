export type LeadingState = 'IMPROVING' | 'STEADY' | 'WORSENING' | 'WITHHELD'

export interface LeadingSignal {
  id: string
  name: string
  question: string
  state: LeadingState
  value: number | null
  unit: string
  rule: string
  /** 계산에 쓴 종목 수와 전체 종목 수 */
  valid: number
  total: number
}

export interface LeadingAssessment {
  verdict: LeadingState
  score: number
  asOfDate: string
  rule: string
  signals: LeadingSignal[]
}

export interface LeadingCompany {
  symbol: string
  name: string
  country: string
  change1MPct: number | null
  change3MPct: number | null
  aboveAverage: boolean | null
  /** 200일 평균과의 차이(%) */
  averageGapPct: number | null
  /** 마지막 확정 거래일. 받지 못했거나 너무 오래됐으면 null */
  asOfDate: string | null
}

export interface LeadingSector {
  name: string
  aboveAveragePct: number | null
  companies: LeadingCompany[]
}

/** 95% 구간. 계산할 수 없으면 null */
export interface Interval {
  value: number | null
  low: number | null
  high: number | null
}

export interface LeadingHalf {
  from: string | null
  to: string | null
  signalDays: number
  hitPct: number | null
  baselinePct: number | null
  lift: number | null
}

export interface LeadingScore {
  signalDays: number
  hitPct: number | null
  /** 신호 뒤 비율에서 평소 비율을 뺀 값(%p) */
  lift: Interval
  episodes: number
  episodeHits: number
  missedPct: number | null
  firstHalf: LeadingHalf
  secondHalf: LeadingHalf
}

export interface LeadingHorizon {
  days: number
  label: string
  /** 신뢰 등급을 정하는 기간인지 */
  primary: boolean
  from: string
  to: string
  evaluatedDays: number
  baselinePct: number
  signal: LeadingScore
  alternative: LeadingScore
  /** 대표 기업 신호의 차이 - 단순 대안의 차이(%p) */
  advantage: Interval
}

export interface LeadingValidation {
  grade: 'VERIFIED' | 'REFERENCE'
  gradeReasons: string[]
  creditIncluded: boolean
  stressRule: string
  alternativeName: string
  horizons: LeadingHorizon[]
}

export interface LeadingResponse {
  status: 'PREPARING' | 'READY' | 'PARTIAL' | 'FAILED'
  refreshing: boolean
  lastAttemptFailed: boolean
  lastAttemptAt: string | null
  computedAt: string | null
  collection: { total: number; fetched: number; cached: string[]; missing: string[] } | null
  assessment: LeadingAssessment | null
  sectors: LeadingSector[]
  validation: LeadingValidation | null
}
