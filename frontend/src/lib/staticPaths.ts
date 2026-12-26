/**
 * 정적 배포(Cloudflare Pages)에서 사용하는 파일 경로 변환.
 * 백엔드 StaticSnapshotExporter.sanitizeKey와 동일한 규칙을 유지합니다.
 */
export function sanitizeSnapshotKey(key: string): string {
  return key.replace(/[^A-Za-z0-9._-]/g, '_')
}

export function staticHistoryPath(key: string, range: string): string {
  return `/data/history/${sanitizeSnapshotKey(key)}_${range.toUpperCase()}.json`
}
