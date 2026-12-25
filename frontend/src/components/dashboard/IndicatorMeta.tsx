import {
  cadenceOf,
  formatAsOf,
  formatFetchedAt,
  skippedComparison,
  splitChangeLabel,
} from '@/lib/asOf'
import type { Cadence } from '@/lib/asOf'
import type { SignalLevel } from '@/types/macro'
import { cn } from '@/lib/utils'

/** 상태 배지 색: 안정 초록 · 주의 주황 · 위험 빨강 · 보통 회색 */
export function badgeVariant(signal: SignalLevel) {
  switch (signal) {
    case 'POSITIVE':
      return 'positive' as const
    case 'WARNING':
      return 'warning' as const
    case 'RISK':
      return 'risk' as const
    default:
      return 'secondary' as const
  }
}

/** 변화 방향은 ▲/▼로만 나타냅니다. 색은 위험 상태 전용이라 변화량에는 쓰지 않습니다. */
export function DirectionalChange({ change }: { change: string }) {
  const n = parseFloat(change) || 0
  return (
    <span
      className={cn('font-semibold tabular-nums', n ? 'text-foreground' : 'text-muted-foreground')}
    >
      {n ? `${n > 0 ? '▲' : '▼'} ${change}` : change.replace(/^[+-]/, '')}
    </span>
  )
}

/** 변화량과, 중간 관측이 빠졌을 때의 실제 비교 대상 */
export function ChangeValue({ changeLabel }: { changeLabel: string }) {
  const { change, period } = splitChangeLabel(changeLabel)
  return (
    <span title={period ? `변화 기준: ${period}` : undefined}>
      <DirectionalChange change={change} />
      <SkippedComparison changeLabel={changeLabel} />
    </span>
  )
}

/** 중간 관측이 빠졌을 때만 실제 비교 대상을 변화량 옆에 적습니다. */
export function SkippedComparison({ changeLabel }: { changeLabel: string }) {
  const target = skippedComparison(changeLabel)
  if (!target) return null
  return (
    <span className="text-muted-foreground text-[11px] font-normal whitespace-nowrap">
      {' '}
      ({target})
    </span>
  )
}

/** 기준일. null은 샘플 데이터, undefined는 기준일을 내려주지 않는 구버전 API입니다. */
export function AsOfDate({
  date,
  cadence = '일간',
  className,
}: {
  date?: string | null
  cadence?: Cadence
  className?: string
}) {
  if (date === undefined) return null
  return (
    <span
      title={date ? `마지막 관측일 ${date}` : '실데이터를 받지 못했습니다'}
      className={cn('text-muted-foreground whitespace-nowrap tabular-nums', className)}
    >
      {date ? formatAsOf(date, cadence) : '미수집'}
    </span>
  )
}

export function Dot() {
  return (
    <span aria-hidden className="text-muted-foreground/60">
      ·
    </span>
  )
}

/** 호출 실패/봇 차단으로 직전 정상 캐시를 표시할 때 수집 일시를 함께 표기합니다. */
export function CachedBadge({
  cached,
  fetchedAt,
  className,
}: {
  cached?: boolean
  fetchedAt?: string | null
  className?: string
}) {
  if (!cached) return null
  const label = formatFetchedAt(fetchedAt)
  const full = fetchedAt
    ? new Date(fetchedAt).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul' })
    : '이전 정상 수집'
  return (
    <span
      title={`최신 호출이 실패해 캐싱된 데이터를 표시 중입니다. (마지막 정상 수집: ${full} KST)`}
      className={cn(
        'inline-flex items-center rounded border border-amber-300 bg-amber-50 px-1.5 py-0.5 text-[11px] font-semibold whitespace-nowrap text-amber-800 tabular-nums dark:border-amber-800/60 dark:bg-amber-950/50 dark:text-amber-200',
        className
      )}
    >
      캐시{label ? ` · ${label}` : ''}
    </span>
  )
}

/** 현재값 · 변화량 · 기준일 (+ 캐시 시 수집 일시) */
export function IndicatorMeta({
  value,
  changeLabel,
  asOfDate,
  cached,
  fetchedAt,
}: {
  value: string
  changeLabel: string
  asOfDate?: string | null
  cached?: boolean
  fetchedAt?: string | null
}) {
  return (
    <span className="inline-flex flex-wrap items-center gap-1 text-xs whitespace-nowrap">
      <span className="text-foreground text-[13px] font-bold tabular-nums">{value}</span>
      <Dot />
      <ChangeValue changeLabel={changeLabel} />
      {asOfDate !== undefined && <Dot />}
      <AsOfDate date={asOfDate} cadence={cadenceOf(changeLabel)} className="text-[11px]" />
      <CachedBadge cached={cached} fetchedAt={fetchedAt} />
    </span>
  )
}
