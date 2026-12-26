import assert from 'node:assert/strict'
import test from 'node:test'
import { sanitizeSnapshotKey, staticHistoryPath } from './staticPaths.ts'

test('정적 스냅샷 파일명은 특수문자를 밑줄로 바꾼다', () => {
  assert.equal(sanitizeSnapshotKey('^GSPC'), '_GSPC')
  assert.equal(sanitizeSnapshotKey('DX-Y.NYB'), 'DX-Y.NYB')
  assert.equal(sanitizeSnapshotKey('BZ=F'), 'BZ_F')
  assert.equal(sanitizeSnapshotKey('KRW=X'), 'KRW_X')
})

test('정적 히스토리 경로는 대문자 range와 안전한 키를 사용한다', () => {
  assert.equal(staticHistoryPath('^VIX', '1y'), '/data/history/_VIX_1Y.json')
  assert.equal(staticHistoryPath('DGS10', '3M'), '/data/history/DGS10_3M.json')
})
