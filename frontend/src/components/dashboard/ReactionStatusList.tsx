import { AsOfDate, CachedBadge, Dot } from '@/components/dashboard/IndicatorMeta'
import { PositionTrack } from '@/components/dashboard/PositionTrack'
import { HelpButton, SectionTitle, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { cadenceOf, splitChangeLabel } from '@/lib/asOf'
import { cn } from '@/lib/utils'
import type { CoupledReaction, IndicatorHelp, SignalLevel } from '@/types/macro'

/** 색은 국면 판정과 같은 절대 위험 기준만 나타냅니다. */
const TONES: Record<SignalLevel, { marker: string; text: string; legend: string }> = {
  POSITIVE: {
    marker: 'bg-emerald-600 dark:bg-emerald-500',
    text: 'text-emerald-700 dark:text-emerald-400',
    legend: '안정',
  },
  WARNING: {
    marker: 'bg-amber-500',
    text: 'text-amber-700 dark:text-amber-400',
    legend: '주의',
  },
  RISK: {
    marker: 'bg-rose-600 dark:bg-rose-500',
    text: 'text-rose-700 dark:text-rose-400',
    legend: '위험',
  },
  NEUTRAL: {
    marker: 'bg-slate-500 dark:bg-slate-400',
    text: 'text-muted-foreground',
    legend: '중립·참고',
  },
}

/** 값이 높을수록 긴축인 NFCI는 '유동성'이라고 쓰면 막대 방향과 반대로 읽혀 이름을 바꿉니다. */
const LABELS: Record<string, string> = { LIQUIDITY: '금융여건 (NFCI · 높을수록 긴축)' }

const ARROWS = { UP: '▲', DOWN: '▼', FLAT: '' }

interface ReactionStatusListProps {
  reactions: CoupledReaction[]
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey: (key: string) => void
}

/** 현재값 · 직전 변화 · 1년 위치 · 절대 위험 기준을 한 번에 보여 주는 연쇄 반응 상태 */
export function ReactionStatusList({
  reactions,
  onOpenHelp,
  onSelectChartKey,
}: ReactionStatusListProps) {
  return (
    <>
      <div className="flex flex-col gap-1.5 border-b pb-2.5">
        <SectionTitle title="현재 연쇄 반응 상태" sub="지금 수준과 최근 변화를 함께 표시" />
        <div className="text-muted-foreground flex flex-wrap items-center gap-x-4 gap-y-1 text-xs">
          <span className="text-foreground/80 font-medium">
            색 = 위험 기준(국면 판정과 동일) · 점 = 최근 1년 중 위치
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

      <div className="grid grid-cols-1 gap-x-8 gap-y-4 lg:grid-cols-2">
        {reactions.map((r) => {
          const tone = TONES[r.signal]
          const label = LABELS[r.id] ?? r.label
          return (
            <div key={r.id} className="flex min-w-0 flex-col gap-1">
              <div className="flex items-center justify-between gap-2">
                <div className="flex min-w-0 items-center gap-1.5">
                  <SelectableLabel label={label} onSelect={() => onSelectChartKey(r.indicatorKey)} />
                  <HelpButton label={label} onClick={() => onOpenHelp(r.help)} />
                </div>
                <span
                  title="최근 1년 중 위치와 직전 변화 방향"
                  className="bg-secondary shrink-0 rounded-md border px-2 py-0.5 text-xs font-bold"
                >
                  {r.statusText}
                </span>
              </div>

              <div className="flex flex-wrap items-center gap-x-1.5 text-xs">
                <span className={cn('text-base font-extrabold tabular-nums', tone.text)}>
                  {r.formattedValue}
                </span>
                <Dot />
                <span className="font-semibold tabular-nums">
                  {ARROWS[r.changeDirection]} {splitChangeLabel(r.changeLabel).change}
                </span>
                <Dot />
                <AsOfDate
                  date={r.asOfDate}
                  cadence={cadenceOf(r.changeLabel)}
                  className="text-[11px]"
                />
                <CachedBadge cached={r.cached} fetchedAt={r.fetchedAt} />
              </div>

              <PositionTrack position={r.percentile1Y} markerClassName={tone.marker} />

              <p className="text-muted-foreground text-[11px]">
                <span className={cn('font-semibold', tone.text)}>{r.signalText}</span> ·{' '}
                {r.signalRule}
              </p>
            </div>
          )
        })}
      </div>
    </>
  )
}
