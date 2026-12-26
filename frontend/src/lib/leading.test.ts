import assert from 'node:assert/strict'
import { test } from 'node:test'
import type { LeadingHorizon, LeadingResponse, LeadingScore, LeadingValidation } from '../types/leading'
import {
  collectionNotice,
  comparisonSentence,
  episodeText,
  gradeText,
  intervalText,
  percent,
  pollDelay,
  resultSentence,
  signed,
  verdictView,
  yearMonth,
} from './leading.ts'
import { routeOf } from './useRoute.ts'

const half = { from: null, to: null, signalDays: 0, hitPct: null, baselinePct: null, lift: null }
const score: LeadingScore = {
  signalDays: 100,
  hitPct: 34.4,
  lift: { value: 12, low: -8, high: 26 },
  episodes: 14,
  episodeHits: 6,
  missedPct: 80,
  firstHalf: half,
  secondHalf: half,
}
const horizon: LeadingHorizon = {
  days: 63,
  label: '3개월',
  primary: true,
  from: '2012-10-10',
  to: '2026-09-24',
  evaluatedDays: 3508,
  baselinePct: 22.4,
  signal: score,
  alternative: score,
  advantage: { value: 0, low: -1, high: 1 },
}
const response: LeadingResponse = {
  status: 'READY',
  refreshing: false,
  lastAttemptFailed: false,
  lastAttemptAt: null,
  computedAt: null,
  collection: { total: 21, fetched: 21, cached: [], missing: [] },
  assessment: null,
  sectors: [],
  validation: null,
}

test('주소에서 화면을 고른다', () => {
  assert.equal(routeOf('#/leading'), 'leading')
  assert.equal(routeOf('#/leading/'), 'leading')
  assert.equal(routeOf('#/simulator'), 'simulator')
  assert.equal(routeOf('#/'), 'regime')
  assert.equal(routeOf('#/unknown'), 'regime')
  assert.equal(routeOf(''), 'regime')
})

test('참고용이면 제목과 배지가 앞날을 단정하지 않는다', () => {
  const reference = verdictView('WORSENING', 'REFERENCE')
  assert.equal(reference.variant, 'secondary')
  assert.match(reference.text, /참고용/)
  assert.doesNotMatch(reference.headline, /조짐/)
  assert.equal(verdictView('WORSENING', 'VERIFIED').variant, 'warning')
  assert.match(verdictView('WORSENING', 'VERIFIED').headline, /조짐/)
  // 개선 신호는 검증하지 않았으므로 등급과 관계없이 참고용입니다.
  assert.equal(verdictView('IMPROVING', 'VERIFIED').variant, 'secondary')
  assert.equal(verdictView('WITHHELD', 'VERIFIED').text, '판정 보류')
  assert.equal(gradeText(null), '과거 검증 없음')
  assert.equal(gradeText({ grade: 'REFERENCE' } as LeadingValidation), '악화 신호 참고용')
})

test('숫자는 부호와 단위를 붙이고 없으면 대시로 적는다', () => {
  assert.equal(signed(1.25, '%'), '+1.3%')
  assert.equal(signed(-1.24, '%'), '-1.2%')
  assert.equal(signed(-0.04, '%'), '0.0%')
  assert.equal(signed(null, '%'), '-')
  assert.equal(percent(null), '-')
  assert.equal(intervalText(score.lift), '-8 ~ +26%p')
  assert.equal(intervalText({ value: 1, low: null, high: null }), '계산 불가')
  assert.equal(yearMonth('2012-10-10'), '2012.10')
})

test('검증 결과를 평소와 비교해 적는다', () => {
  assert.equal(
    resultSentence(horizon),
    '이 신호가 켜진 뒤 3개월 안에 시장 불안이 커진 비율 34%, 평소 22%'
  )
  assert.match(resultSentence({ ...horizon, signal: { ...score, hitPct: null } }), /켜진 적이 없습니다/)
  assert.equal(episodeText(score), '14번 중 6번')
  assert.equal(episodeText({ ...score, episodes: 0, episodeHits: 0 }), '없음')
})

test('대안과의 차이가 0을 걸치면 낫다고 하지 않는다', () => {
  const compare = (low: number | null, high: number | null) =>
    comparisonSentence({ ...horizon, advantage: { value: 0, low, high } }, '대안')
  assert.match(compare(-1, 1), /근거가 없습니다/)
  assert.match(compare(1, 3), /더 잘/)
  assert.match(compare(-3, -1), /못했습니다/)
  assert.match(compare(null, null), /충분하지 않습니다/)
})

test('수집 상태에 따라 안내하고 계산 중일 때만 다시 확인한다', () => {
  assert.equal(collectionNotice(response), null)
  assert.equal(
    collectionNotice({
      ...response,
      lastAttemptFailed: true,
      collection: { total: 21, fetched: 19, cached: ['JP모건'], missing: ['엔비디아'] },
    }),
    '최근 수집에 실패해 이전 결과를 보여 줍니다 · 받지 못해 제외: 엔비디아 · 이전 값 사용: JP모건.'
  )
  assert.equal(pollDelay(response), null)
  assert.equal(pollDelay({ ...response, status: 'PREPARING', refreshing: true }), 2000)
  assert.equal(pollDelay({ ...response, refreshing: true }), 5000)
})
