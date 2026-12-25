import assert from 'node:assert/strict'
import { test } from 'node:test'
import type { ShockComponent, SimulatorPayload, ThemeImpactItem } from '../types/macro'
import { matchDaily } from './macroEngine.ts'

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
