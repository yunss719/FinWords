import type { CoupledReaction, SimulatorPayload, ThemeImpactItem } from '@/types/macro'

export type Scores = Record<string, number>
export type ThemeGroup = ThemeImpactItem['group']

export interface ScoredTheme extends ThemeImpactItem {
  score: number
  topFactor: string
}

/** 이 점수부터 우호·부담으로 분류합니다. */
export const THEME_THRESHOLD = 14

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

/**
 * 원인 점수(-100 ~ +100)로 테마별 예상 영향을 계산합니다.
 * explainBy가 'driver'면 연쇄 반응을 거친 몫까지 원인 5축으로 되돌려 가장 큰 이유를 찾습니다.
 */
export function scoreThemes(
  simulator: SimulatorPayload,
  shocks: Scores,
  group: ThemeGroup,
  explainBy: 'factor' | 'driver' = 'factor'
): ScoredTheme[] {
  const state = { ...shocks, ...computeReactions(simulator.reactions, shocks) }

  return simulator.themes
    .filter((t) => t.group === group)
    .map((item) => {
      const contributions: Scores = {}
      const add = (key: string, v: number) => (contributions[key] = (contributions[key] ?? 0) + v)
      for (const [key, weight] of Object.entries(item.weights)) {
        const reaction =
          explainBy === 'driver' ? simulator.reactions.find((r) => r.id === key) : undefined
        if (reaction) {
          for (const [driver, w] of Object.entries(reaction.weights)) {
            add(driver, (shocks[driver] ?? 0) * w * weight)
          }
        } else {
          add(key, (state[key] ?? 0) * weight)
        }
      }
      const [topKey, topValue] = Object.entries(contributions).reduce(
        (best, cur) => (Math.abs(cur[1]) > Math.abs(best[1]) ? cur : best),
        ['', 0]
      )
      return {
        ...item,
        score: clamp(weightedSum(item.weights, state) / 1.5, -100, 100),
        topFactor:
          Math.abs(topValue) >= 8
            ? `${FACTOR_LABELS[topKey] ?? topKey} ${topValue > 0 ? '우호' : '부담'}`
            : '중립 구간',
      }
    })
    .sort((a, b) => b.score - a.score)
}
