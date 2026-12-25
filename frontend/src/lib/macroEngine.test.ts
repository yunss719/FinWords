import assert from 'node:assert/strict'
import { test } from 'node:test'
import type {
  CoupledReaction,
  ShockComponent,
  SimulatorPayload,
  ThemeImpactItem,
} from '../types/macro'
import { computeReactions, matchDaily, scoreThemes } from './macroEngine.ts'

const cause = (cadence: string, asOfDate: string | null, rawScore: number) =>
  ({ cadence, asOfDate, rawScore }) as ShockComponent

const theme = (over: Partial<ThemeImpactItem>) =>
  ({
    group: 'THEME',
    weights: { OIL: 1, FX: 1, FEAR: 1 },
    asOfDate: '2026-12-23',
    change1DPct: 1,
    changePeriod: '1D',
    demo: false,
    ...over,
  }) as ThemeImpactItem

const simulator = {
  reactions: [],
  themes: [],
  presets: [],
  drivers: [
    { id: 'OIL', components: [cause('일간', '2026-12-23', 30)] },
    // 위안화는 한국시간 오전에 다음 날짜로 먼저 넘어갑니다.
    { id: 'FX', components: [cause('월간', '2026-12-23', 90), cause('일간', '2026-12-24', -90)] },
    { id: 'FEAR', components: [cause('일간', '2026-12-23', 15), cause('일간', null, 80)] },
  ],
} as unknown as SimulatorPayload

test('ETF와 날짜가 같은 일간 원인만 점수에 넣는다', () => {
  assert.deepEqual(matchDaily(simulator, theme({})), { result: 'MATCH', score: 30, causeCount: 2 })
  assert.equal(matchDaily(simulator, theme({ change1DPct: -1 })).result, 'MISMATCH')
})

test('다른 날짜의 ETF는 그 날짜의 원인으로 비교한다', () => {
  assert.deepEqual(matchDaily(simulator, theme({ asOfDate: '2026-12-24', change1DPct: -0.5 })), {
    result: 'MATCH',
    score: -60,
    causeCount: 1,
  })
})

test('비교할 수 없으면 제외한다', () => {
  const excluded = (over: Partial<ThemeImpactItem>) =>
    assert.equal(matchDaily(simulator, theme(over)).result, 'EXCLUDED')
  excluded({ asOfDate: '2026-12-22' }) // 같은 날 원인 없음
  excluded({ asOfDate: null, demo: true })
  excluded({ changePeriod: '12/21 대비' })
  excluded({ change1DPct: 0 })
  excluded({ weights: { OIL: 0.1 } }) // 점수가 보합 범위
})

const reaction = (id: string, weights: Record<string, number>) => ({ id, weights }) as CoupledReaction

test('연쇄 반응은 원인의 가중합이고 ±100에서 멈춘다', () => {
  const reactions = [reaction('RY', { RATE: 0.8, LABOR: -0.4 }), reaction('USD', { RATE: 2 })]
  assert.deepEqual(computeReactions(reactions, { RATE: 50, LABOR: 25 }), { RY: 30, USD: 100 })
  assert.deepEqual(computeReactions(reactions, {}), { RY: 0, USD: 0 }) // 미수집 원인은 0
})

test('테마 점수는 높은 순서이고 원인별 기여의 합과 같다', () => {
  const payload = {
    drivers: [],
    presets: [],
    reactions: [reaction('RY', { RATE: 2 }), reaction('FEAR_X', { FEAR: 0.5 })],
    themes: [
      theme({ id: 'growth', weights: { RY: -0.9, FEAR_X: -0.6 } }),
      theme({ id: 'bank', weights: { RATE: 0.6, RY: 0.3 } }),
      theme({ id: 'sector', group: 'GICS', weights: { RATE: 1 } }),
    ],
  } as unknown as SimulatorPayload
  const scored = scoreThemes(payload, { RATE: 80, FEAR: 40 }, 'THEME')

  assert.deepEqual(
    scored.map((t) => t.id),
    ['bank', 'growth']
  )
  // RY는 160이 아니라 상한 100으로 계산합니다: (-0.9 * 100 - 0.6 * 20) / 1.5
  assert.equal(scored[1].score, -68)
  assert.equal(scored[1].drivers[0].id, 'RATE')
  for (const t of scored) {
    const sum = t.drivers.reduce((total, d) => total + d.value, 0)
    assert.ok(Math.abs(sum - t.score) < 1e-9)
  }
})

test('원인이 모두 0이면 강세·약세가 생기지 않는다', () => {
  const payload = { ...simulator, themes: [theme({})] } as SimulatorPayload
  const [t] = scoreThemes(payload, { OIL: 0, FX: 0, FEAR: 0 }, 'THEME')
  assert.equal(t.score, 0)
  assert.equal(t.topFactor, '뚜렷한 원인 없음')
})
