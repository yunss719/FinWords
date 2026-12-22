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
  percentile1Y: number
  description: string
  updatedAt: string
  demo: boolean
  help?: IndicatorHelp
}

export interface RegimeAssessment {
  code: string
  title: string
  summary: string
  tone: SignalLevel
  riskScore: number
  keyDrivers: string[]
}

export interface SimulatorFactor {
  id: string
  label: string
  indicatorKey: string
  formattedValue: string
  changeLabel: string
  liveShock: number
  lowLabel: string
  highLabel: string
  help: IndicatorHelp
}

export interface CoupledReaction {
  id: string
  label: string
  indicatorKey: string
  formattedValue: string
  changeLabel: string
  liveLevel: number
  lowLabel: string
  highLabel: string
  higherIsRisk: boolean
  weights: Record<string, number>
  help: IndicatorHelp
}

export interface ThemeImpactItem {
  id: string
  group: 'GICS' | 'THEME'
  name: string
  ticker: string
  formattedPrice: string
  change1DPct: number
  change1DLabel: string
  ma20GapPct: number
  weights: Record<string, number>
  help: IndicatorHelp
  demo: boolean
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

export interface MarketOverviewResponse {
  generatedAt: string
  dataSource: 'LIVE' | 'PARTIAL' | 'DEMO'
  regime: RegimeAssessment
  coreIndicators: IndicatorSnapshot[]
  riskSignals: IndicatorSnapshot[]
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
