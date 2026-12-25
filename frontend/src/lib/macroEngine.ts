import type { CoupledReaction, SimulatorPayload, ThemeImpactItem } from '@/types/macro'

export type Scores = Record<string, number>
export type ThemeGroup = ThemeImpactItem['group']

export interface ScoredTheme extends ThemeImpactItem {
  score: number
  topFactor: string
  /** 원인 5축별 기여 점수. 모두 더하면 score가 됩니다. 절댓값이 큰 순서입니다. */
  drivers: { id: string; value: number }[]
}

/** 이 점수부터 강세·약세로 분류합니다. */
export const THEME_THRESHOLD = 14

/** 가중합을 -100 ~ +100 범위로 맞추는 나눗수 */
const THEME_DIVISOR = 1.5

export const FACTOR_LABELS: Record<string, string> = {
  POLICY_RATE: '금리',
  OIL_SUPPLY: '유가',
  TRADE_TARIFF: '관세',
  LABOR_STRESS: '고용',
  MARKET_FEAR: '공포(VIX)',
  LIQUIDITY: '유동성',
  REAL_YIELD: '실질금리',
  INFLATION: '물가',
  USD_FX: '달러',
  CREDIT_RISK: '신용',
  RISK_APPETITE: '위험선호',
}

export function clamp(v: number, min: number, max: number) {
  return Math.max(min, Math.min(max, v))
}

export function fmtSigned(v: number) {
  const n = Math.round(v)
  return `${n > 0 ? '+' : ''}${n}`
}

function weightedSum(weights: Scores, state: Scores) {
  return Object.entries(weights).reduce((sum, [key, w]) => sum + (state[key] ?? 0) * w, 0)
}

export function computeReactions(reactions: CoupledReaction[], shocks: Scores): Scores {
  return Object.fromEntries(
    reactions.map((r) => [r.id, clamp(weightedSum(r.weights, shocks), -100, 100)])
  )
}

/** 연쇄 반응을 거친 몫까지 원인 5축으로 되돌립니다. 상한(±100)에 걸린 만큼은 비례해서 줄입니다. */
function attributeToDrivers(
  weights: Scores,
  reactions: CoupledReaction[],
  state: Scores,
  shocks: Scores,
  score: number
) {
  const totals: Scores = {}
  const add = (id: string, v: number) => (totals[id] = (totals[id] ?? 0) + v)
  for (const [key, weight] of Object.entries(weights)) {
    const reaction = reactions.find((r) => r.id === key)
    if (!reaction) {
      add(key, (state[key] ?? 0) * weight)
      continue
    }
    const raw = weightedSum(reaction.weights, shocks)
    const kept = raw ? state[key] / raw : 1
    for (const [driver, w] of Object.entries(reaction.weights)) {
      add(driver, (shocks[driver] ?? 0) * w * kept * weight)
    }
  }
  const sum = Object.values(totals).reduce((a, b) => a + b, 0)
  const scale = sum ? score / sum : 1 / THEME_DIVISOR
  return Object.entries(totals)
    .map(([id, v]) => ({ id, value: v * scale }))
    .sort((a, b) => Math.abs(b.value) - Math.abs(a.value))
}

function scoreTheme(item: ThemeImpactItem, reactions: CoupledReaction[], shocks: Scores): ScoredTheme {
  const state = { ...shocks, ...computeReactions(reactions, shocks) }
  const [topKey, topValue] = Object.entries(item.weights)
    .map(([key, weight]): [string, number] => [key, (state[key] ?? 0) * weight])
    .reduce((best, cur) => (Math.abs(cur[1]) > Math.abs(best[1]) ? cur : best), ['', 0])
  const score = clamp(weightedSum(item.weights, state) / THEME_DIVISOR, -100, 100)
  return {
    ...item,
    score,
    drivers: attributeToDrivers(item.weights, reactions, state, shocks, score),
    topFactor:
      Math.abs(topValue) >= 8
        ? `${FACTOR_LABELS[topKey] ?? topKey} ${topValue > 0 ? '+' : '-'}`
        : '뚜렷한 원인 없음',
  }
}

/** 원인 점수(-100 ~ +100)로 테마별 예상 영향을 계산해 높은 순서로 돌려줍니다. */
export function scoreThemes(
  simulator: SimulatorPayload,
  shocks: Scores,
  group: ThemeGroup
): ScoredTheme[] {
  return simulator.themes
    .filter((t) => t.group === group)
    .map((item) => scoreTheme(item, simulator.reactions, shocks))
    .sort((a, b) => b.score - a.score)
}

export interface DailyMatch {
  result: 'MATCH' | 'MISMATCH' | 'EXCLUDED'
  /** ETF와 기준일이 같은 일간 원인만으로 계산한 점수 */
  score: number
  /** 그 점수에 쓰인 원인 수 */
  causeCount: number
}

/**
 * 실제 1D 등락과 예상 방향을 비교합니다. 시장마다 날짜가 넘어가는 시각이 달라서, ETF와 기준일이 같은 일간 원인만
 * 씁니다. 하루치 등락이 아니거나 점수가 보합이면 비교하지 않습니다.
 */
export function matchDaily(simulator: SimulatorPayload, item: ThemeImpactItem): DailyMatch {
  const shocks: Scores = {}
  let causeCount = 0
  for (const driver of simulator.drivers) {
    const sameDay = driver.components.filter(
      (c) => c.cadence === '일간' && c.asOfDate && c.asOfDate === item.asOfDate && c.rawScore !== 0
    )
    causeCount += sameDay.length
    shocks[driver.id] = clamp(sameDay.reduce((sum, c) => sum + c.rawScore, 0), -100, 100)
  }
  const { score } = scoreTheme(item, simulator.reactions, shocks)
  const comparable =
    !item.demo &&
    (item.changePeriod ?? '1D') === '1D' &&
    item.change1DPct !== 0 &&
    Math.abs(score) >= THEME_THRESHOLD
  const result = !comparable
    ? 'EXCLUDED'
    : score > 0 === item.change1DPct > 0
      ? 'MATCH'
      : 'MISMATCH'
  return { result, score, causeCount }
}
