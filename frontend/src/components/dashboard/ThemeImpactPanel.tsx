import { useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import { AsOfDate, CachedBadge, DirectionalChange, Dot } from '@/components/dashboard/IndicatorMeta'
import { HelpButton, SectionTitle, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  FACTOR_LABELS,
  THEME_THRESHOLD,
  fmtSigned,
  matchDaily,
  scoreThemes,
} from '@/lib/macroEngine'
import type { DailyMatch, ScoredTheme, Scores, ThemeGroup } from '@/lib/macroEngine'
import { formatAsOf } from '@/lib/asOf'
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
  /**
   * 최신 지표 기준일 때만 켭니다. 원인별 기여와 실제 1D 일치 여부를 보여 주고, 처음에는 강세·약세 상위만 펼칩니다.
   */
  live?: boolean
  /** 전체를 펼쳤을 때 제목과 테마 목록 사이에 넣을 내용 */
  children?: ReactNode
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey?: (key: string) => void
}

const SHOWN_DRIVERS = 3
const TOP_COUNT = 3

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

/** 등락률이 직전 거래일 하루치인지. 중간 거래일 값이 빠지면 아닙니다. */
const isOneDay = (item: ScoredTheme) => (item.changePeriod ?? '1D') === '1D'

/** 어떤 날짜의 원인 몇 개로 비교했는지와 그 결과 */
function MatchLine({ item, match }: { item: ScoredTheme; match: DailyMatch }) {
  if (item.demo || !item.asOfDate) return <>비교 제외 (미수집)</>
  if (!isOneDay(item)) return <>비교 제외 (직전 거래일 결측)</>
  const date = formatAsOf(item.asOfDate, '일간').replace(' 기준', '')
  if (!match.causeCount) return <>비교 제외 ({date} 일간 원인 없음)</>
  return (
    <span
      className="tabular-nums"
      title="ETF와 기준일이 같은 일간 원인만으로 다시 계산한 점수입니다. 배지 점수에는 주간·월간 자료와 다른 날짜의 원인도 들어갑니다."
    >
      {date} 원인 {match.causeCount}건 기준 · {fmtSigned(match.score)} ·{' '}
      <span className={cn(match.result !== 'EXCLUDED' && 'text-foreground font-semibold')}>
        {{ MATCH: '일치', MISMATCH: '불일치', EXCLUDED: '비교 제외' }[match.result]}
      </span>
    </span>
  )
}

interface ThemeCardProps {
  item: ScoredTheme
  /** 있으면 원인별 기여와 실제 등락 비교를 함께 보여 줍니다. */
  match?: DailyMatch
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey?: (key: string) => void
}

function ThemeCard({ item, match, onOpenHelp, onSelectChartKey }: ThemeCardProps) {
  const isPos = item.score >= THEME_THRESHOLD
  const isNeg = item.score <= -THEME_THRESHOLD
  const pct = 50 + item.score / 2

  return (
    <div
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

      {match && <DriverContributions drivers={item.drivers} />}

      <div className="flex flex-wrap items-center justify-between gap-x-2 text-xs">
        <span className="text-muted-foreground inline-flex min-w-0 items-baseline gap-1">
          <span className="truncate">{item.ticker}</span>
          {item.asOfDate !== undefined && <Dot />}
          <AsOfDate date={item.asOfDate} className="text-[11px]" />
        </span>
        <span
          title={isOneDay(item) ? '직전 거래일 대비 실제 등락률' : '표시한 날짜 대비 실제 등락률'}
          className="shrink-0"
        >
          {match ? '실제' : '현재'} {item.changePeriod ?? '1D'}{' '}
          {item.demo ? '-' : <DirectionalChange change={item.change1DLabel} />}
        </span>
      </div>

      {item.cached && (
        <CachedBadge cached={item.cached} fetchedAt={item.fetchedAt} className="w-fit" />
      )}
      {match ? (
        <div className="text-muted-foreground mt-auto border-t border-slate-900/10 pt-1.5 text-[11px] dark:border-white/10">
          <MatchLine item={item} match={match} />
        </div>
      ) : (
        <div className="text-muted-foreground flex items-center justify-between gap-2 text-[11px]">
          <span className="truncate">{item.topFactor}</span>
          <span className="shrink-0 tabular-nums">
            MA20{' '}
            {item.demo ? '-' : `${item.ma20GapPct >= 0 ? '+' : ''}${item.ma20GapPct.toFixed(1)}%`}
          </span>
        </div>
      )}
    </div>
  )
}

export function ThemeImpactPanel({
  no,
  title,
  sub,
  description,
  simulator,
  shocks,
  live = false,
  children,
  onOpenHelp,
  onSelectChartKey,
}: ThemeImpactPanelProps) {
  const [group, setGroup] = useState<ThemeGroup>('THEME')
  const [expanded, setExpanded] = useState(false)
  const themes = useMemo(() => scoreThemes(simulator, shocks, group), [simulator, shocks, group])
  const matches = useMemo(
    () =>
      live ? new Map(themes.map((t) => [t.id, matchDaily(simulator, t)] as const)) : undefined,
    [live, simulator, themes]
  )
  const count = (result: DailyMatch['result']) =>
    [...(matches?.values() ?? [])].filter((m) => m.result === result).length
  const groupLabel = group === 'THEME' ? '핵심 테마' : 'GICS'

  const renderCard = (item: ScoredTheme) => (
    <ThemeCard
      key={item.id}
      item={item}
      match={matches?.get(item.id)}
      onOpenHelp={onOpenHelp}
      onSelectChartKey={onSelectChartKey}
    />
  )
  const tops = [
    { label: '강세', items: themes.filter((t) => t.score > 0).slice(0, TOP_COUNT) },
    { label: '약세', items: themes.filter((t) => t.score < 0).slice(-TOP_COUNT).reverse() },
  ]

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
                'focus-visible:ring-ring rounded-md px-3 py-1 text-xs font-bold outline-none focus-visible:ring-2 tabular-nums transition-colors',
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

      {live && (
        <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
          <span className="tabular-nums">
            예상 방향과 실제 1D:{' '}
            <span className="font-bold">
              일치 {count('MATCH')} / 불일치 {count('MISMATCH')}
            </span>
            <span className="text-muted-foreground"> · 비교 제외 {count('EXCLUDED')}</span>
          </span>
          <Button
            variant="outline"
            size="sm"
            aria-expanded={expanded}
            onClick={() => setExpanded((v) => !v)}
          >
            {expanded ? '상위만 보기' : `${groupLabel} ${themes.length}개 전체 펼치기`}
          </Button>
        </div>
      )}

      {live && !expanded ? (
        <div className="grid grid-cols-1 gap-x-4 gap-y-3 lg:grid-cols-2">
          {tops.map(({ label, items }) => (
            <div key={label} className="flex min-w-0 flex-col gap-1.5">
              <h4 className="text-xs font-bold">
                {label} TOP {TOP_COUNT}
              </h4>
              {items.length ? (
                <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-3">{items.map(renderCard)}</div>
              ) : (
                <p className="text-muted-foreground text-xs">{label} 방향의 테마가 없습니다</p>
              )}
            </div>
          ))}
        </div>
      ) : (
        <>
          {children}
          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
            {themes.map(renderCard)}
          </div>
        </>
      )}
    </div>
  )
}
