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

/**
 * 원인 점수(-100 ~ +100)로 테마별 예상 영향을 계산합니다.
 */
export function scoreThemes(
  simulator: SimulatorPayload,
  shocks: Scores,
  group: ThemeGroup
): ScoredTheme[] {
  const state = { ...shocks, ...computeReactions(simulator.reactions, shocks) }

  return simulator.themes
    .filter((t) => t.group === group)
    .map((item) => {
      const contributions: Scores = {}
      for (const [key, weight] of Object.entries(item.weights)) {
        contributions[key] = (state[key] ?? 0) * weight
      }
      const [topKey, topValue] = Object.entries(contributions).reduce(
        (best, cur) => (Math.abs(cur[1]) > Math.abs(best[1]) ? cur : best),
        ['', 0]
      )
      const score = clamp(weightedSum(item.weights, state) / THEME_DIVISOR, -100, 100)
      return {
        ...item,
        score,
        drivers: attributeToDrivers(item.weights, simulator.reactions, state, shocks, score),
        topFactor:
          Math.abs(topValue) >= 8
            ? `${FACTOR_LABELS[topKey] ?? topKey} ${topValue > 0 ? '+' : '-'}`
            : '뚜렷한 원인 없음',
      }
    })
    .sort((a, b) => b.score - a.score)
}
