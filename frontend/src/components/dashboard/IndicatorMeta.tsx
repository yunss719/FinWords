import { cadenceOf, formatAsOf, splitChangeLabel } from '@/lib/asOf'
import type { Cadence } from '@/lib/asOf'
import { cn } from '@/lib/utils'

/** 오르면 시장에 우호적인 지표. 나머지(금리·유가·환율·VIX 등)는 오르면 부담으로 봅니다. */
const HIGHER_IS_GOOD = new Set([
  '^GSPC',
  '^IXIC',
  '^KS11',
  '^SOX',
  'T10Y2Y',
  'CNN_FG',
  'RSP_SPY',
  'COPPER_GOLD',
])

/** 변화량만 표시합니다. 색은 화면 전체 규칙(초록 우호 · 빨강 부담)을 따릅니다. */
export function ChangeValue({
  changeLabel,
  indicatorKey,
  className,
}: {
  changeLabel: string
  indicatorKey: string
  className?: string
}) {
  const { change, period } = splitChangeLabel(changeLabel)
  const n = /^[+-]/.test(change) ? parseFloat(change) : 0
  const good = n > 0 === HIGHER_IS_GOOD.has(indicatorKey)
  return (
    <span
      title={period ? `변화 기준: ${period}` : undefined}
      className={cn(
        'font-semibold tabular-nums',
        !n
          ? 'text-muted-foreground'
          : good
            ? 'text-emerald-700 dark:text-emerald-400'
            : 'text-rose-700 dark:text-rose-400',
        className
      )}
    >
      {change}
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
      title={date ? `마지막 관측일 ${date}` : '실데이터를 받지 못해 샘플 값을 표시 중입니다'}
      className={cn('text-muted-foreground whitespace-nowrap tabular-nums', className)}
    >
      {date ? formatAsOf(date, cadence) : '샘플'}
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

/** 현재값 · 변화량 · 기준일 */
export function IndicatorMeta({
  value,
  changeLabel,
  indicatorKey,
  asOfDate,
}: {
  value: string
  changeLabel: string
  indicatorKey: string
  asOfDate?: string | null
}) {
  return (
    <span className="inline-flex items-center gap-1 text-xs whitespace-nowrap">
      <span className="text-foreground text-[13px] font-bold tabular-nums">{value}</span>
      <Dot />
      <ChangeValue changeLabel={changeLabel} indicatorKey={indicatorKey} />
      {asOfDate !== undefined && <Dot />}
      <AsOfDate date={asOfDate} cadence={cadenceOf(changeLabel)} className="text-[11px]" />
    </span>
  )
}
