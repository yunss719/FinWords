import type { SimulatorFactor, SimulatorPreset } from '@/types/macro'

export type StepValues = Record<string, number>

export interface StepOption {
  value: number
  /** 시장에서 통용되는 단계 이름 */
  name: string
  detail?: string
}

export interface StepScale {
  id: string
  label: string
  /** 현재 값이 가리키는 실제 지표 */
  basis: string
  step: number
  /** 충격 점수 100에 해당하는 변화 폭 */
  fullScale: number
  /** 작은 눈금 사이에서 항상 글자를 표시할 간격 */
  majorEvery: number
  options: StepOption[]
  /** 부호를 포함한 변화량. 예: +0.50%p, +$15 */
  formatDelta: (value: number) => string
  formatTick: (value: number) => string
  /** 현재 실제 값에 가정을 더한 값 */
  project: (current: number, delta: number) => string
  /** 실제 지표에 더할 수 없는 단위라면 현재 값 자리에 표시할 문구 */
  baselineText?: string
}

const sign = (v: number) => (v > 0 ? '+' : v < 0 ? '-' : '')

export const STEP_SCALES: Record<string, StepScale> = {
  POLICY_RATE: {
    id: 'POLICY_RATE',
    label: '통화정책 · 금리',
    basis: '미 2년물',
    step: 0.25,
    fullScale: 1,
    majorEvery: 0.5,
    options: [
      { value: -1, name: '울트라 스텝', detail: '100bp 인하 · 위기 대응에 거론되는 극단적 폭' },
      { value: -0.75, name: '자이언트 스텝', detail: '75bp 인하 · 급격한 침체를 막는 이례적 조치' },
      { value: -0.5, name: '빅 스텝', detail: '50bp 인하 · 경기 하강에 빠른 대응' },
      { value: -0.25, name: '베이비 스텝', detail: '25bp 인하 · 가장 일반적인 점진적 조정' },
      { value: 0, name: '동결', detail: '기준금리 유지' },
      { value: 0.25, name: '베이비 스텝', detail: '25bp 인상 · 가장 일반적인 점진적 조정' },
      { value: 0.5, name: '빅 스텝', detail: '50bp 인상 · 물가·환율 압박 시 빠른 대응' },
      { value: 0.75, name: '자이언트 스텝', detail: '75bp 인상 · 강한 인플레이션 억제용 이례적 조치' },
      { value: 1, name: '울트라 스텝', detail: '100bp 인상 · 초강도 긴축 시 거론되는 극단적 폭' },
    ],
    formatDelta: (v) => `${sign(v)}${Math.abs(v).toFixed(2)}%p`,
    formatTick: (v) => (v ? `${sign(v)}${Math.abs(v).toFixed(2)}` : '0'),
    project: (current, delta) => `${Math.max(0, current + delta).toFixed(2)}%`,
  },
  OIL_SUPPLY: {
    id: 'OIL_SUPPLY',
    label: '에너지 · 유가',
    basis: '브렌트유',
    step: 5,
    fullScale: 30,
    majorEvery: 10,
    options: [
      { value: -30, name: '역 오일 쇼크' },
      { value: -25, name: '급락' },
      { value: -20, name: '급락' },
      { value: -15, name: '추세 하락' },
      { value: -10, name: '추세 하락' },
      { value: -5, name: '소폭 하락' },
      { value: 0, name: '보합' },
      { value: 5, name: '소폭 상승' },
      { value: 10, name: '추세 상승' },
      { value: 15, name: '추세 상승' },
      { value: 20, name: '급등' },
      { value: 25, name: '급등' },
      { value: 30, name: '오일 쇼크' },
    ],
    formatDelta: (v) => `${sign(v)}$${Math.abs(v)}`,
    formatTick: (v) => (v ? `${sign(v)}$${Math.abs(v)}` : '0'),
    project: (current, delta) => `$${Math.max(0, current + delta).toFixed(1)}`,
  },
  TRADE_TARIFF: {
    id: 'TRADE_TARIFF',
    label: '관세 · 무역 갈등',
    basis: '평균 관세율',
    step: 10,
    fullScale: 40,
    majorEvery: 10,
    options: [
      { value: -20, name: '완화' },
      { value: -10, name: '소폭 완화' },
      { value: 0, name: '현행 유지' },
      { value: 10, name: '표적 관세' },
      { value: 20, name: '광범위 관세' },
      { value: 30, name: '보복 격화' },
      { value: 40, name: '초고율 충돌' },
    ],
    formatDelta: (v) => `${sign(v)}${Math.abs(v)}%p`,
    formatTick: (v) => (v ? `${sign(v)}${Math.abs(v)}%p` : '0'),
    // 제공되는 실제 값은 불확실성 지수라 관세율(%p)을 더할 수 없습니다.
    baselineText: '현행',
    project: (_current, delta) => (delta ? `현행 ${sign(delta)}${Math.abs(delta)}%p` : '현행'),
  },
  LABOR_STRESS: {
    id: 'LABOR_STRESS',
    label: '고용 · 경기 둔화',
    basis: '신규 실업수당',
    step: 20,
    fullScale: 100,
    majorEvery: 20,
    options: [
      { value: -40, name: '고용 강한 개선' },
      { value: -20, name: '개선' },
      { value: 0, name: '유지' },
      { value: 20, name: '소폭 증가' },
      { value: 40, name: '둔화 신호' },
      { value: 60, name: '경계 구간' },
      { value: 80, name: '침체 경고' },
      { value: 100, name: '급격한 악화' },
    ],
    formatDelta: (v) => `${sign(v)}${Math.abs(v)}K`,
    formatTick: (v) => (v ? `${sign(v)}${Math.abs(v)}K` : '0'),
    project: (current, delta) => `${Math.max(0, current + delta).toFixed(0)}K`,
  },
  MARKET_FEAR: {
    id: 'MARKET_FEAR',
    label: '지정학 · 시장 공포',
    basis: 'VIX',
    step: 5,
    fullScale: 25,
    majorEvery: 5,
    options: [
      { value: -10, name: '극단적 안정' },
      { value: -5, name: '완화' },
      { value: 0, name: '현행 유지' },
      { value: 5, name: '경계 진입' },
      { value: 10, name: '변동성 확대' },
      { value: 15, name: '공포 구간' },
      { value: 20, name: '고공포' },
      { value: 25, name: '패닉 급등' },
    ],
    formatDelta: (v) => `${sign(v)}${Math.abs(v)}pt`,
    formatTick: (v) => (v ? `${sign(v)}${Math.abs(v)}` : '0'),
    // VIX는 역사적으로 9 아래로 내려간 적이 거의 없어 하한을 둡니다.
    project: (current, delta) =>
      current + delta < 9 ? '9.0 수준' : (current + delta).toFixed(1),
  },
}

/** 막대 위에 적을 현재 값과 가정한 값. 미수집이면 샘플 값을 현재 값처럼 보이지 않게 변화량만 적습니다. */
export function stepValues(
  scale: StepScale,
  driver: Pick<SimulatorFactor, 'asOfDate' | 'formattedValue'>,
  value: number
): { baseline: string; projected: string } {
  if (!scale.baselineText && driver.asOfDate === null) {
    return { baseline: '미수집', projected: value ? scale.formatDelta(value) : '변화 없음' }
  }
  const current = Number(driver.formattedValue.replace(/[^0-9.-]/g, ''))
  return {
    baseline: scale.baselineText ?? driver.formattedValue,
    projected: scale.project(current, value),
  }
}

export function scaleRange(scale: StepScale) {
  return { min: scale.options[0].value, max: scale.options[scale.options.length - 1].value }
}

export function stepOption(scale: StepScale, value: number): StepOption {
  return scale.options.find((o) => o.value === value) ?? { value, name: '' }
}

/** 배지 문구. 예: "빅 스텝 +0.50%p", 0이면 "동결" */
export function stepBadge(scale: StepScale, value: number): string {
  const { name } = stepOption(scale, value)
  return value === 0 ? name : `${name} ${scale.formatDelta(value)}`
}

/**
 * 실전 단위 변화량을 가중치 엔진 입력(-100 ~ +100)으로 바꿉니다.
 * 0(현행)이 항상 0점이고 fullScale이 100점인 선형 변환이라, 범위가 비대칭인 지표도
 * 같은 폭이면 오르든 내리든 같은 세기로 계산됩니다. 예: 빅 스텝 0.50%p → 50, 유가 -$15 → -50
 */
export function toShockScore(id: string, value: number): number {
  const scale = STEP_SCALES[id]
  if (!scale) return 0
  return Math.max(-100, Math.min(100, (value / scale.fullScale) * 100))
}

export function toShockScores(steps: StepValues): Record<string, number> {
  return Object.fromEntries(Object.entries(steps).map(([id, v]) => [id, toShockScore(id, v)]))
}

export const ZERO_STEPS: StepValues = Object.fromEntries(
  Object.keys(STEP_SCALES).map((id) => [id, 0])
)

const PRESET_STEPS: Record<string, StepValues> = {
  RATE_HIKE: { POLICY_RATE: 0.75, LABOR_STRESS: 20, MARKET_FEAR: 5 },
  OIL_SHOCK: { POLICY_RATE: 0.25, OIL_SUPPLY: 30, MARKET_FEAR: 15 },
  TARIFF_WAR: { POLICY_RATE: 0.25, TRADE_TARIFF: 30, LABOR_STRESS: 20, MARKET_FEAR: 15 },
  RECESSION: { POLICY_RATE: -0.5, OIL_SUPPLY: -10, LABOR_STRESS: 80, MARKET_FEAR: 15 },
  RATE_CUT: {
    POLICY_RATE: -0.75,
    OIL_SUPPLY: -5,
    TRADE_TARIFF: -10,
    LABOR_STRESS: -20,
    MARKET_FEAR: -5,
  },
}

function fromShockScore(scale: StepScale, score: number): number {
  const { min, max } = scaleRange(scale)
  const snapped = Math.round(((score / 100) * scale.fullScale) / scale.step) * scale.step
  return Math.max(min, Math.min(max, snapped)) || 0
}

/** 프리셋의 스텝 값. 표에 없는 새 프리셋은 백엔드 점수를 가장 가까운 스텝에 맞춥니다. */
export function presetSteps(preset: SimulatorPreset): StepValues {
  const mapped = PRESET_STEPS[preset.id]
  if (mapped) return { ...ZERO_STEPS, ...mapped }
  return Object.fromEntries(
    Object.values(STEP_SCALES).map((s) => [s.id, fromShockScore(s, preset.shocks[s.id] ?? 0)])
  )
}

export function sameSteps(a: StepValues, b: StepValues): boolean {
  return Object.keys(STEP_SCALES).every((id) => (a[id] ?? 0) === (b[id] ?? 0))
}
