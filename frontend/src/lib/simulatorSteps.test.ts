import assert from 'node:assert/strict'
import { test } from 'node:test'
import type { SimulatorPreset } from '../types/macro'
import {
  STEP_SCALES,
  ZERO_STEPS,
  presetSteps,
  sameSteps,
  scaleRange,
  stepBadge,
  stepValues,
  toShockScore,
  toShockScores,
} from './simulatorSteps.ts'

const rate = STEP_SCALES.POLICY_RATE

test('실전 단위를 원점 대칭인 충격 점수로 바꾼다', () => {
  assert.equal(toShockScore('POLICY_RATE', 0.5), 50)
  assert.equal(toShockScore('OIL_SUPPLY', -15), -50)
  assert.equal(toShockScore('TRADE_TARIFF', 40), 100)
  assert.equal(toShockScore('POLICY_RATE', 9), 100)
  assert.equal(toShockScore('UNKNOWN', 1), 0)
  assert.ok(Object.values(toShockScores(ZERO_STEPS)).every((v) => v === 0))
})

test('수집된 지표는 현재 값과 가정 후 값을 보여 준다', () => {
  const driver = { asOfDate: '2026-12-23', formattedValue: '4.85%' }
  assert.deepEqual(stepValues(rate, driver, 0.25), { baseline: '4.85%', projected: '5.10%' })
  assert.deepEqual(stepValues(STEP_SCALES.MARKET_FEAR, { ...driver, formattedValue: '15.7' }, -10), {
    baseline: '15.7',
    projected: '9.0 수준',
  })
})

test('미수집 지표는 샘플 값 없이 변화량만 보여 준다', () => {
  const sample = { asOfDate: null, formattedValue: '4.12%' }
  assert.deepEqual(stepValues(rate, sample, 0.25), { baseline: '미수집', projected: '+0.25%p' })
  assert.deepEqual(stepValues(rate, sample, 0), { baseline: '미수집', projected: '변화 없음' })
  for (const scale of Object.values(STEP_SCALES)) {
    const { baseline, projected } = stepValues(scale, { ...sample, formattedValue: '1234' }, scale.step)
    assert.doesNotMatch(baseline + projected, /12\d\d/)
  }
  // 관세는 지수가 아니라 현행 관세율 대비라 수집 여부와 무관합니다.
  assert.equal(stepValues(STEP_SCALES.TRADE_TARIFF, sample, 10).projected, '현행 +10%p')
})

test('프리셋은 막대 눈금 위의 값이 된다', () => {
  const preset = (id: string, shocks = {}) => ({ id, shocks }) as SimulatorPreset
  for (const id of ['RATE_HIKE', 'OIL_SHOCK', 'TARIFF_WAR', 'RECESSION', 'RATE_CUT']) {
    for (const [key, value] of Object.entries(presetSteps(preset(id)))) {
      assert.ok(STEP_SCALES[key].options.some((o) => o.value === value), `${id} ${key} ${value}`)
    }
  }
  const unknown = presetSteps(preset('NEW', { POLICY_RATE: 52, MARKET_FEAR: -90 }))
  assert.equal(unknown.POLICY_RATE, 0.5)
  assert.equal(unknown.MARKET_FEAR, scaleRange(STEP_SCALES.MARKET_FEAR).min)
  assert.equal(unknown.OIL_SUPPLY, 0)
})

test('배지와 초기 상태 비교', () => {
  assert.equal(stepBadge(rate, 0), '동결')
  assert.equal(stepBadge(rate, -0.5), '빅 스텝 -0.50%p')
  assert.ok(sameSteps({}, ZERO_STEPS))
  assert.ok(!sameSteps({ OIL_SUPPLY: 5 }, ZERO_STEPS))
})
