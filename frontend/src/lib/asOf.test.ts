import assert from 'node:assert/strict'
import { test } from 'node:test'
import type { MarketOverviewResponse, RefreshStatus } from '../types/macro'
import {
  cadenceOf,
  formatAsOf,
  formatAsOfSummary,
  formatFetchedAt,
  formatKst,
  formatRefreshStatus,
  refreshNotice,
  skippedComparison,
  splitChangeLabel,
  summarizeAsOf,
} from './asOf.ts'

const year = new Date().getFullYear()

test('변화 문구를 값과 비교 기간으로 나눈다', () => {
  assert.deepEqual(splitChangeLabel('+0bp (1D)'), { change: '+0bp', period: '1D' })
  assert.deepEqual(splitChangeLabel('월물 교체'), { change: '월물 교체', period: '' })
  assert.equal(cadenceOf('+3K (주간, 12/5 대비)'), '주간')
  assert.equal(cadenceOf('-0.20%p (9월 대비)'), '월간')
  assert.equal(cadenceOf('+1.00% (12/22 대비)'), '일간')
  assert.equal(cadenceOf('월물 교체'), '일간')
  assert.equal(skippedComparison('+3K (주간, 12/5 대비)'), '12/5 대비')
  assert.equal(skippedComparison('+1.00% (1D)'), '')
})

test('기준일은 주기에 맞게 줄이고 올해가 아니면 연도를 붙인다', () => {
  assert.equal(formatAsOf(`${year}-03-09`, '일간'), '3/9 기준')
  assert.equal(formatAsOf(`${year}-03-09`, '주간'), '3/9 주간 기준')
  assert.equal(formatAsOf(`${year}-03-01`, '월간'), '3월 기준')
  assert.equal(formatAsOf('2019-12-31', '일간'), '19/12/31 기준')
  assert.equal(formatAsOf('2019-12-01', '월간'), '19년 12월 기준')
})

test('수집 시각은 KST로, 자정은 00시로 적는다', () => {
  assert.equal(formatKst('2026-12-23T09:30:00+09:00'), '12/23 09:30')
  assert.equal(formatKst('2026-12-23T15:05:00Z'), '12/24 00:05')
  assert.equal(formatFetchedAt('2026-12-23T00:30:00Z'), '12/23 09:30 수집')
  assert.equal(formatFetchedAt(null), '')
  assert.equal(formatFetchedAt('not a date'), '')
})

const status = (over: Partial<RefreshStatus>): RefreshStatus => ({
  attemptedAt: '2026-12-25T16:30:00+09:00',
  lastSuccessAt: '2026-12-24T09:30:00+09:00',
  succeeded: 0,
  cached: 50,
  missing: 1,
  skipped: false,
  ...over,
})

test('실패한 시도는 마지막 수집 시각과 구분해 적는다', () => {
  assert.equal(formatRefreshStatus(status({})), '마지막 수집 12/24 09:30 · 최근 시도 12/25 16:30 실패')
  assert.equal(formatRefreshStatus(status({ succeeded: 3 })), '마지막 수집 12/24 09:30')
  assert.equal(
    formatRefreshStatus(status({ lastSuccessAt: null, cached: 0 })),
    '수집 이력 없음 · 최근 시도 12/25 16:30 실패'
  )
})

test('새로고침 안내는 새로 받지 않았을 때만 나온다', () => {
  assert.equal(refreshNotice(status({ succeeded: 51 })), '')
  assert.equal(refreshNotice(status({ succeeded: 51, skipped: true })), '방금 갱신됨 · 최신 캐시 유지')
  assert.match(refreshNotice(status({ skipped: true })), /방금 시도함/)
  assert.match(refreshNotice(status({})), /이전 값을 유지/)
  assert.match(refreshNotice(status({ cached: 0 })), /수집한 자료가 없습니다/)
})

test('기준일 요약은 같은 지표를 한 번만 센다', () => {
  const brent = { key: 'BZ=F', asOfDate: `${year}-12-23`, changeLabel: '+1% (1D)', cached: true }
  const overview = {
    coreIndicators: [brent, { key: 'UNRATE', asOfDate: `${year}-11-01`, changeLabel: '0 (월간)' }],
    auxiliaryIndicators: [{ key: 'EPUTRADE', asOfDate: null, changeLabel: '+5% (월간)' }],
    globalIndices: [{ key: '^GSPC', asOfDate: `${year}-12-22`, changeLabel: '+1% (1D)' }],
    macroFxCommodities: [brent],
    simulator: { drivers: [], reactions: [], themes: [{ ticker: 'XLK', asOfDate: null }] },
  } as unknown as MarketOverviewResponse
  const summary = summarizeAsOf(overview)
  assert.deepEqual(summary, {
    parts: ['일간 12/22~12/23', '월간 11월'],
    sampleCount: 2,
    cachedCount: 1,
  })
  assert.equal(
    formatAsOfSummary(summary),
    '기준일 일간 12/22~12/23 · 월간 11월 · 캐시 유지 1개 · 미수집 2개'
  )
  assert.equal(formatAsOfSummary({ parts: [], sampleCount: 0, cachedCount: 0 }), '')
})
