export type SignalLevel = 'POSITIVE' | 'NEUTRAL' | 'WARNING' | 'RISK'

export interface IndicatorHelp {
  title: string
  summary: string
  whenHigh: string
  whenLow: string
  causalLinks: string[]
  stockImpact: string
}

export interface IndicatorPoint {
  date: string
  value: number
}

export interface IndicatorDetail {
  key: string
  label: string
  formattedValue: string
  changeLabel: string
  asOfDate?: string | null
}

export interface IndicatorSnapshot {
  key: string
  label: string
  category: string
  source: string
  value: number
  formattedValue: string
  changeValue: number
  changeLabel: string
  unit: string
  signal: SignalLevel
  signalText: string
  /** 최근 1년 중 위치 (0~100). 값 자체가 0~100 점수인 지표는 null */
  percentile1Y: number | null
  positionBasis: 'PERCENTILE_1Y' | 'SCORE_0_100'
  description: string
  updatedAt: string
  demo: boolean
  /** 이번 호출 실패/차단으로 직전 정상 캐시를 유지 중인지 여부 */
  cached?: boolean
  help?: IndicatorHelp
  /** 마지막 관측일 (yyyy-MM-dd). 샘플 데이터면 null */
  asOfDate?: string | null
  /** 카드에 함께 보여 줄 보조 값 */
  detail?: IndicatorDetail | null
  /** 지수·환율 테이블에 표시할 지표의 고정 성격 태그 */
  role?: string | null
  /** 5거래일 전 대비 변화율(%). 가격 지표가 아니면 null */
  change5DPct?: number | null
  /** 최근 1년 최고 종가 대비(%, 0 이하). 가격 지표가 아니면 null */
  fromHigh1YPct?: number | null
}

export interface RegimeAssessment {
  code: string
  title: string
  summary: string
  tone: SignalLevel
  riskScore: number
  keyDrivers: string[]
  /** 판정에 쓰는 지표 중 실제로 수집한 비중(%) */
  coveragePct: number
}

/** 원인 점수를 만든 자료 하나 */
export interface ShockComponent {
  indicatorKey: string
  label: string
  cadence: '일간' | '주간' | '월간'
  asOfDate?: string | null
  /** 발표 후 지난 날짜(추정). 일간·샘플 자료면 null */
  daysSinceRelease: number | null
  /** 0~1. 1이면 비중을 줄이지 않은 자료 */
  decayWeight: number
  rawScore: number
  effectiveScore: number
  /** 점수에서 뺀 이유. 반영했으면 null */
  excludedReason?: string | null
}

export interface SimulatorFactor {
  id: string
  label: string
  indicatorKey: string
  formattedValue: string
  changeLabel: string
  liveShock: number
  /** 오래된 주간·월간 자료의 비중을 줄인 점수 */
  effectiveShock: number
  /** 일간 자료만의 점수 */
  dailyShock: number
  components: ShockComponent[]
  lowLabel: string
  highLabel: string
  help: IndicatorHelp
  /** 마지막 관측일 (yyyy-MM-dd). 샘플 데이터면 null */
  asOfDate?: string | null
  cached?: boolean
  fetchedAt?: string | null
}

export interface CoupledReaction {
  id: string
  label: string
  indicatorKey: string
  formattedValue: string
  changeLabel: string
  /** 최근 1년 중 위치 (0~100) */
  percentile1Y: number
  /** 절대 위험 기준. 지표 배지와 같은 임계값을 씁니다. */
  signal: SignalLevel
  signalText: string
  signalRule: string
  changeDirection: 'UP' | 'DOWN' | 'FLAT'
  statusText: string
  lowLabel: string
  highLabel: string
  higherIsRisk: boolean
  weights: Record<string, number>
  help: IndicatorHelp
  /** 마지막 관측일 (yyyy-MM-dd). 샘플 데이터면 null */
  asOfDate?: string | null
  cached?: boolean
  fetchedAt?: string | null
}

export interface ThemeImpactItem {
  id: string
  group: 'GICS' | 'THEME'
  name: string
  ticker: string
  formattedPrice: string
  change1DPct: number
  change1DLabel: string
  /** 비교 기간. 정상이면 "1D", 중간 거래일이 빠졌으면 "12/22 대비" */
  changePeriod?: string
  ma20GapPct: number
  weights: Record<string, number>
  help: IndicatorHelp
  demo: boolean
  /** 마지막 관측일 (yyyy-MM-dd). 샘플 데이터면 null */
  asOfDate?: string | null
  cached?: boolean
  fetchedAt?: string | null
}

export interface SimulatorPreset {
  id: string
  label: string
  description: string
  shocks: Record<string, number>
}

export interface SimulatorPayload {
  drivers: SimulatorFactor[]
  reactions: CoupledReaction[]
  themes: ThemeImpactItem[]
  presets: SimulatorPreset[]
}

export interface RefreshStatus {
  /** 마지막 수집 시도 시각 */
  attemptedAt: string
  /** 하나라도 실제로 수집한 마지막 시각. 없으면 null */
  lastSuccessAt: string | null
  succeeded: number
  cached: number
  missing: number
  /** 직전 수집 직후라 재수집을 건너뛴 응답인지 */
  skipped: boolean
}

export interface MarketOverviewResponse {
  generatedAt: string
  dataSource: 'LIVE' | 'PARTIAL' | 'CACHED' | 'DEMO'
  refresh: RefreshStatus
  regime: RegimeAssessment
  coreIndicators: IndicatorSnapshot[]
  auxiliaryIndicators: IndicatorSnapshot[]
  globalIndices: IndicatorSnapshot[]
  macroFxCommodities: IndicatorSnapshot[]
  simulator: SimulatorPayload
}

export interface HistoryResponse {
  key: string
  label: string
  unit: string
  range: string
  demo: boolean
  points: IndicatorPoint[]
}
