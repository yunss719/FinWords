import { cn } from '@/lib/utils'

interface PositionTrackProps {
  /** 0(최저) ~ 100(최고) */
  position: number
  low?: string
  high?: string
  /** 점이 뜻하는 값의 이름 */
  label?: string
  /** 점 색. 기본은 색에 의미가 없는 중립색 */
  markerClassName?: string
}

/** 최저와 최고 사이에 현재 위치를 점으로 찍는 막대 */
export function PositionTrack({
  position,
  low = '1년 최저',
  high = '최고',
  label = '최근 1년 중 위치',
  markerClassName = 'bg-slate-500 dark:bg-slate-400',
}: PositionTrackProps) {
  const pct = Math.max(0, Math.min(100, position))
  const text = `${label} ${Math.round(pct)}`
  return (
    <div className="text-muted-foreground flex items-center gap-2 text-[11px] whitespace-nowrap">
      <span>{low}</span>
      <div
        role="meter"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(pct)}
        title={`${text} (0 최저 ~ 100 최고)`}
        className="relative h-3 flex-1"
      >
        <div className="bg-secondary absolute inset-x-0 top-1/2 h-1.5 -translate-y-1/2 rounded-full border" />
        {/* 점(12px)이 양 끝에서 잘리지 않게 이동 범위를 줄입니다. */}
        <div
          className={cn(
            'border-card absolute top-0 size-3 rounded-full border-2 shadow-[0_0_0_1px_rgba(15,23,42,0.25)]',
            markerClassName
          )}
          style={{ left: `calc(${pct}% - ${(pct / 100) * 12}px)` }}
        />
      </div>
      <span>{high}</span>
    </div>
  )
}
