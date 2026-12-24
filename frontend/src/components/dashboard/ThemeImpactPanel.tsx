import { useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import { AsOfDate, CachedBadge, Dot } from '@/components/dashboard/IndicatorMeta'
import { HelpButton, SectionTitle, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { Badge } from '@/components/ui/badge'
import { FACTOR_LABELS, THEME_THRESHOLD, fmtSigned, scoreThemes } from '@/lib/macroEngine'
import type { ScoredTheme, Scores, ThemeGroup } from '@/lib/macroEngine'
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
  /** 최신 지표 기준일 때만 전달합니다. 원인별 기여와, 일간 원인만으로 본 실제 등락 일치 여부를 표시합니다. */
  dailyShocks?: Scores
  /** 제목과 테마 목록 사이에 넣을 내용 */
  children?: ReactNode
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey?: (key: string) => void
}

const SHOWN_DRIVERS = 3

/** 어떤 원인이 이 테마를 올리고(+) 내리는지(-) 큰 순서로 보여 줍니다. */
function DriverContributions({ drivers }: { drivers: ScoredTheme['drivers'] }) {
  const visible = drivers.filter((d) => Math.round(d.value) !== 0)
  const shown = visible.slice(0, SHOWN_DRIVERS)
  const rest = visible.slice(SHOWN_DRIVERS)
  if (!shown.length) {
    return <p className="text-muted-foreground text-[11px]">작용한 원인이 거의 없습니다</p>
  }
  return (
    <ul aria-label="원인별 기여" className="flex flex-col gap-0.5 text-[11px]">
      {shown.map(({ id, value }) => {
        const good = value > 0
        return (
          <li key={id} className="grid grid-cols-[5.75rem_1fr_1.75rem] items-center gap-1.5">
            <span className="truncate">
              {FACTOR_LABELS[id] ?? id}{' '}
              <span
                className={cn(
                  'font-semibold',
                  good
                    ? 'text-emerald-700 dark:text-emerald-400'
                    : 'text-rose-700 dark:text-rose-400'
                )}
              >
                {good ? '+' : '-'}
              </span>
            </span>
            <span className="h-1.5">
              <span
                className={cn('block h-full rounded-full', good ? 'bg-emerald-600' : 'bg-rose-600')}
                style={{ width: `${Math.max(4, Math.min(100, Math.abs(value) * 2))}%` }}
              />
            </span>
            <span className="text-right font-semibold tabular-nums">{fmtSigned(value)}</span>
          </li>
        )
      })}
      {rest.length > 0 && (
        <li className="text-muted-foreground tabular-nums">
          그 외 {rest.map((d) => `${FACTOR_LABELS[d.id] ?? d.id} ${fmtSigned(d.value)}`).join(' · ')}
        </li>
      )}
    </ul>
  )
}

/** 실제 1D 등락과의 비교. 하루 전 등락과 시차가 맞지 않는 주간·월간 원인은 뺀 점수로 판정합니다. */
function DailyMatch({ item, dailyScore }: { item: ScoredTheme; dailyScore: number }) {
  if (item.demo) return <>비교 제외</>
  const expected = `일간 원인만 ${fmtSigned(dailyScore)}`
  if (Math.abs(dailyScore) < THEME_THRESHOLD || item.change1DPct === 0) {
    return <span className="tabular-nums">{expected} · 비교 제외</span>
  }
  const match = dailyScore > 0 === item.change1DPct > 0
  return (
    <span className="tabular-nums">
      {expected} ·{' '}
      <span className="text-foreground font-semibold">
        {match ? '일치' : '불일치'}
      </span>
    </span>
  )
}

export function ThemeImpactPanel({
  no,
  title,
  sub,
  description,
  simulator,
  shocks,
  dailyShocks,
  children,
  onOpenHelp,
  onSelectChartKey,
}: ThemeImpactPanelProps) {
  const [group, setGroup] = useState<ThemeGroup>('THEME')
  const themes = useMemo(
    () => scoreThemes(simulator, shocks, group),
    [simulator, shocks, group]
  )
  const dailyScores = useMemo(
    () =>
      dailyShocks &&
      Object.fromEntries(scoreThemes(simulator, dailyShocks, group).map((t) => [t.id, t.score])),
    [simulator, dailyShocks, group]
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

      {children}

      <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
        {themes.map((item) => {
          const isPos = item.score >= THEME_THRESHOLD
          const isNeg = item.score <= -THEME_THRESHOLD
          const pct = 50 + item.score / 2
          const actualUp = item.change1DPct >= 0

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
                  {isPos ? '강세' : isNeg ? '약세' : '보합'} {fmtSigned(item.score)}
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

              {dailyScores && <DriverContributions drivers={item.drivers} />}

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
                  {dailyScores ? '실제 1D' : '현재 1D'} {item.change1DLabel}
                </span>
              </div>

              {item.cached && (
                <CachedBadge cached={item.cached} fetchedAt={item.fetchedAt} className="w-fit" />
              )}
              {dailyScores ? (
                <div className="text-muted-foreground mt-auto border-t border-slate-900/10 pt-1.5 text-[11px] dark:border-white/10">
                  <DailyMatch item={item} dailyScore={dailyScores[item.id] ?? 0} />
                </div>
              ) : (
                <div className="text-muted-foreground flex items-center justify-between gap-2 text-[11px]">
                  <span className="truncate">{item.topFactor}</span>
                  <span className="shrink-0 tabular-nums">
                    {`MA20 ${item.ma20GapPct >= 0 ? '+' : ''}${item.ma20GapPct.toFixed(1)}%`}
                  </span>
                </div>
              )}
            </div>
          )
        })}
      </div>
    </div>
  )
}
