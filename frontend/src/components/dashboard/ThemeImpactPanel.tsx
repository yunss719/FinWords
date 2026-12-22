import { useMemo, useState } from 'react'
import { AsOfDate, Dot } from '@/components/dashboard/IndicatorMeta'
import { HelpButton, SectionTitle, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { Badge } from '@/components/ui/badge'
import { THEME_THRESHOLD, fmtSigned, scoreThemes } from '@/lib/macroEngine'
import type { Scores, ThemeGroup } from '@/lib/macroEngine'
import { cn } from '@/lib/utils'
import type { IndicatorHelp, SimulatorPayload } from '@/types/macro'

const TABS: { group: ThemeGroup; label: string }[] = [
  { group: 'THEME', label: '핵심 테마' },
  { group: 'GICS', label: 'GICS' },
]

interface ThemeImpactPanelProps {
  no?: string
  title: string
  sub: string
  description: string
  simulator: SimulatorPayload
  shocks: Scores
  /** 최신 지표 기준일 때만 실제 등락과 방향이 맞았는지 표시합니다. */
  compareActual?: boolean
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey?: (key: string) => void
}

export function ThemeImpactPanel({
  no,
  title,
  sub,
  description,
  simulator,
  shocks,
  compareActual = false,
  onOpenHelp,
  onSelectChartKey,
}: ThemeImpactPanelProps) {
  const [group, setGroup] = useState<ThemeGroup>('THEME')
  const themes = useMemo(
    () => scoreThemes(simulator, shocks, group, compareActual ? 'driver' : 'factor'),
    [simulator, shocks, group, compareActual]
  )

  return (
    <div className="bg-card flex flex-col gap-3 rounded-xl border p-4 shadow-xs">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <SectionTitle no={no} title={title} sub={sub} />
          <p className="text-muted-foreground mt-1 text-xs">{description}</p>
        </div>
        <div className="bg-secondary inline-flex items-center gap-0.5 rounded-lg border p-0.5">
          {TABS.map((tab) => (
            <button
              key={tab.group}
              type="button"
              aria-pressed={group === tab.group}
              onClick={() => setGroup(tab.group)}
              className={cn(
                'rounded-md px-3 py-1 text-xs font-bold tabular-nums transition-colors',
                group === tab.group
                  ? 'bg-slate-900 text-white dark:bg-blue-600'
                  : 'text-muted-foreground hover:text-foreground'
              )}
            >
              {tab.label} {simulator.themes.filter((t) => t.group === tab.group).length}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
        {themes.map((item) => {
          const isPos = item.score >= THEME_THRESHOLD
          const isNeg = item.score <= -THEME_THRESHOLD
          const pct = 50 + item.score / 2
          const actualUp = item.change1DPct >= 0
          const comparable =
            compareActual && (isPos || isNeg) && !item.demo && item.change1DPct !== 0

          return (
            <div
              key={item.id}
              className={cn(
                'flex min-w-0 flex-col gap-2 rounded-lg border border-t-[3px] p-3 transition-colors',
                isPos
                  ? 'border-emerald-200 border-t-emerald-600 bg-emerald-50/60 dark:border-emerald-900/50 dark:border-t-emerald-500 dark:bg-emerald-950/20'
                  : isNeg
                    ? 'border-rose-200 border-t-rose-600 bg-rose-50/60 dark:border-rose-900/50 dark:border-t-rose-500 dark:bg-rose-950/20'
                    : 'bg-secondary/40 border-t-slate-400 dark:border-t-slate-500'
              )}
            >
              <div className="flex items-center justify-between gap-1">
                <div className="flex min-w-0 items-center gap-1">
                  <SelectableLabel
                    label={item.name}
                    onSelect={onSelectChartKey && (() => onSelectChartKey(item.ticker))}
                  />
                  <HelpButton label={item.name} onClick={() => onOpenHelp(item.help)} />
                </div>
                <Badge
                  variant={isPos ? 'positive' : isNeg ? 'risk' : 'secondary'}
                  className="tabular-nums"
                >
                  {compareActual && '예상 '}
                  {isPos ? '우호' : isNeg ? '부담' : '중립'} {fmtSigned(item.score)}
                </Badge>
              </div>

              {/* Center-zero mini impact bar */}
              <div className="relative h-1.5 w-full overflow-hidden rounded-full bg-slate-900/10 dark:bg-white/10">
                <div className="absolute inset-y-0 left-1/2 w-px bg-slate-900/20 dark:bg-white/20" />
                <div
                  className={cn(
                    'absolute inset-y-0 transition-all duration-300',
                    isPos ? 'bg-emerald-600' : isNeg ? 'bg-rose-600' : 'bg-slate-400'
                  )}
                  style={{ left: `${Math.min(50, pct)}%`, width: `${Math.abs(pct - 50)}%` }}
                />
              </div>

              <div className="flex items-center justify-between gap-2 text-xs">
                <span className="text-muted-foreground inline-flex min-w-0 items-baseline gap-1">
                  <span className="truncate">{item.ticker}</span>
                  {item.asOfDate !== undefined && <Dot />}
                  <AsOfDate date={item.asOfDate} className="text-[11px]" />
                </span>
                <span
                  title="직전 거래일 대비 실제 등락률"
                  className={cn(
                    'shrink-0 font-bold tabular-nums',
                    actualUp
                      ? 'text-emerald-700 dark:text-emerald-400'
                      : 'text-rose-700 dark:text-rose-400'
                  )}
                >
                  {compareActual ? '실제 1D' : '현재 1D'} {item.change1DLabel}
                </span>
              </div>

              <div className="text-muted-foreground flex items-center justify-between gap-2 text-[11px]">
                <span className="truncate">{item.topFactor}</span>
                <span className="shrink-0 tabular-nums">
                  {comparable
                    ? actualUp === isPos
                      ? '예상과 일치'
                      : '예상과 엇갈림'
                    : `MA20 ${item.ma20GapPct >= 0 ? '+' : ''}${item.ma20GapPct.toFixed(1)}%`}
                </span>
              </div>
            </div>
          )
        })}
      </div>
    </div>
  )
}
