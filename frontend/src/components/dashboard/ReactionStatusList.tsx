import { CachedBadge } from '@/components/dashboard/IndicatorMeta'
import { PositionTrack } from '@/components/dashboard/PositionTrack'
import { HelpButton, SectionTitle, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { cn } from '@/lib/utils'
import type { CoupledReaction, IndicatorHelp, SignalLevel } from '@/types/macro'

/** 색은 지표 배지와 같은 절대 기준만 나타냅니다. 달러처럼 국면 판정에 쓰지 않는 축도 있습니다. */
const TONES: Record<SignalLevel, { marker: string; legend: string }> = {
  POSITIVE: {
    marker: 'bg-emerald-600 dark:bg-emerald-500',
    legend: '안정',
  },
  WARNING: {
    marker: 'bg-amber-500',
    legend: '주의',
  },
  RISK: {
    marker: 'bg-rose-600 dark:bg-rose-500',
    legend: '위험',
  },
  NEUTRAL: {
    marker: 'bg-slate-500 dark:bg-slate-400',
    legend: '중립·참고',
  },
}

/** 값이 높을수록 긴축인 NFCI는 '유동성'이라고 쓰면 막대 방향과 반대로 읽혀 이름을 바꿉니다. */
const LABELS: Record<string, string> = { LIQUIDITY: '금융여건 (NFCI)' }

/** 높을수록 부담인 축은 '최고'가 좋은 뜻으로 읽히지 않게 막대 끝에 방향을 함께 적습니다. */
const TRACK_ENDS: Record<string, { low?: string; high: string }> = {
  LIQUIDITY: { low: '1년 최저(완화)', high: '최고(긴축)' },
  REAL_YIELD: { high: '최고(부담)' },
  INFLATION: { high: '최고(부담)' },
  USD_FX: { high: '최고(부담)' },
  CREDIT_RISK: { low: '1년 최저(안정)', high: '최고(부담)' },
}

interface ReactionStatusListProps {
  reactions: CoupledReaction[]
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey: (key: string) => void
}

/** 연쇄 반응 6축을 한 줄씩: 기준 색 · 현재값 · 1년 위치 · 최근 방향 */
export function ReactionStatusList({
  reactions,
  onOpenHelp,
  onSelectChartKey,
}: ReactionStatusListProps) {
  return (
    <>
      <div className="flex flex-col gap-1.5 border-b pb-2.5">
        <SectionTitle title="현재 연쇄 반응 상태" sub="1년 중 위치와 최근 방향" />
        <div className="text-muted-foreground flex flex-wrap items-center gap-x-4 gap-y-1 text-xs">
          <span className="text-foreground/80 font-medium">
            색 = 절대 기준 (지표 배지와 동일) · 점 = 최근 1년 중 위치
          </span>
          <span className="flex flex-wrap items-center gap-x-3">
            {(['POSITIVE', 'WARNING', 'RISK', 'NEUTRAL'] as const).map((level) => (
              <span key={level} className="inline-flex items-center gap-1">
                <span className={cn('size-2 rounded-full', TONES[level].marker)} />
                {TONES[level].legend}
              </span>
            ))}
          </span>
        </div>
      </div>

      <ul className="grid grid-cols-1 gap-x-8 gap-y-2.5 lg:grid-cols-2">
        {reactions.map((r) => {
          // 미수집이면 샘플 값으로 매긴 색·방향을 쓰지 않습니다.
          const collected = r.asOfDate !== null
          const tone = TONES[collected ? r.signal : 'NEUTRAL']
          const label = LABELS[r.id] ?? r.label
          return (
            <li
              key={r.id}
              title={
                collected
                  ? `${r.signalText} · ${r.signalRule} (직전 변화 ${r.changeLabel})`
                  : '실데이터를 받지 못했습니다'
              }
              className="grid grid-cols-[minmax(0,1fr)_auto_auto] items-center gap-x-3 gap-y-1 sm:grid-cols-[minmax(0,13rem)_3.5rem_minmax(0,1fr)_auto]"
            >
              <div className="flex min-w-0 items-center gap-1.5">
                <span
                  role="img"
                  aria-label={collected ? r.signalText : '미수집'}
                  className={cn('size-2.5 shrink-0 rounded-full', tone.marker)}
                />
                <SelectableLabel label={label} onSelect={() => onSelectChartKey(r.indicatorKey)} />
                <HelpButton label={label} onClick={() => onOpenHelp(r.help)} />
              </div>
              <span className="text-right text-sm font-bold tabular-nums">
                {collected ? r.formattedValue : '-'}
              </span>
              <div className="order-last col-span-3 min-w-0 sm:order-none sm:col-span-1">
                {collected ? (
                  <PositionTrack
                    position={r.percentile1Y}
                    markerClassName={tone.marker}
                    {...TRACK_ENDS[r.id]}
                  />
                ) : (
                  <span className="text-muted-foreground text-[11px]">미수집</span>
                )}
              </div>
              <span className="flex items-center gap-1">
                <CachedBadge cached={r.cached} fetchedAt={r.fetchedAt} />
                {collected && (
                  <span className="bg-secondary rounded-md border px-2 py-0.5 text-xs font-bold">
                    {r.statusText}
                  </span>
                )}
              </span>
            </li>
          )
        })}
      </ul>
    </>
  )
}
