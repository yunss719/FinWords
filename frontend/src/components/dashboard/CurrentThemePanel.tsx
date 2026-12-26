import { useMemo } from 'react'
import { ThemeImpactPanel } from '@/components/dashboard/ThemeImpactPanel'
import { formatAsOf } from '@/lib/asOf'
import { FACTOR_LABELS, fmtSigned } from '@/lib/macroEngine'
import type {
  IndicatorHelp,
  ShockComponent,
  SimulatorFactor,
  SimulatorPayload,
} from '@/types/macro'

/** 표시할 만큼 비중이 줄어든 자료인지 (99.5% 이상이면 그대로로 봅니다) */
const isDecayed = (c: ShockComponent) => c.decayWeight < 0.995

/** 쓸 수 있는 자료가 하나도 없는 원인. 0점(보합)과 구분합니다. */
const isExcluded = (d: SimulatorFactor) => d.components.every((c) => c.excludedReason)

function ComponentLine({ component: c, showName }: { component: ShockComponent; showName: boolean }) {
  return (
    <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5">
      <span className="text-muted-foreground tabular-nums">
        {showName && `${c.label} ${fmtSigned(c.effectiveScore)} · `}
        {c.asOfDate
          ? `${c.cadence === '월간' ? '월간 ' : ''}${formatAsOf(c.asOfDate, c.cadence)}`
          : '미수집'}
      </span>
      {c.excludedReason && c.asOfDate && (
        <span
          title="선물 월물이 바뀐 날이라 가격 차이를 충격으로 계산하지 않았습니다"
          className="bg-secondary rounded border px-1.5 font-semibold"
        >
          {c.excludedReason} · 점수 제외
        </span>
      )}
      {!c.excludedReason && isDecayed(c) && (
        <span
          title={`발표 후 약 ${c.daysSinceRelease}일 지난 ${c.cadence} 자료라 ${fmtSigned(c.rawScore)}점을 ${fmtSigned(c.effectiveScore)}점으로 줄였습니다`}
          className="rounded border border-amber-300 bg-amber-50 px-1.5 font-semibold text-amber-800 tabular-nums dark:border-amber-800/60 dark:bg-amber-950/50 dark:text-amber-200"
        >
          비중 {Math.round(c.decayWeight * 100)}%로 축소 · 발표 후 {c.daysSinceRelease}일
        </span>
      )}
    </span>
  )
}

/** 이번 계산에 쓰인 원인과 자료의 날짜·주기·비중 */
function CauseSummary({ drivers }: { drivers: SimulatorFactor[] }) {
  const sorted = [...drivers].sort((a, b) => Math.abs(b.effectiveShock) - Math.abs(a.effectiveShock))
  return (
    <div className="bg-secondary/50 flex flex-col gap-2 rounded-lg border p-3">
      <div className="flex flex-wrap items-baseline gap-x-2 text-xs">
        <h4 className="font-bold">이번 계산의 원인</h4>
        <span className="text-muted-foreground">
          평소 변화폭 대비 점수(-100 ~ +100) · 주간·월간 자료는 발표 주기가 지날 때마다 비중이 절반
        </span>
      </div>
      <ul className="grid grid-cols-1 gap-x-5 gap-y-2.5 text-[11px] sm:grid-cols-2 lg:grid-cols-5">
        {sorted.map((d) => (
          <li key={d.id} className="flex min-w-0 flex-col gap-0.5">
            <span className="flex flex-wrap items-baseline gap-x-1.5 text-xs">
              <span className="font-semibold">{FACTOR_LABELS[d.id] ?? d.label}</span>
              <span className="text-sm font-extrabold tabular-nums">
                {isExcluded(d) ? '-' : fmtSigned(d.effectiveShock)}
              </span>
              {d.effectiveShock !== d.liveShock && (
                <span className="text-muted-foreground text-[11px] tabular-nums">
                  (축소 전 {fmtSigned(d.liveShock)})
                </span>
              )}
            </span>
            <span className="text-foreground/80">
              {isExcluded(d)
                ? '계산 제외'
                : Math.abs(d.effectiveShock) < 10
                  ? '보합'
                  : d.effectiveShock > 0
                    ? d.highLabel
                    : d.lowLabel}
            </span>
            {d.components.map((c) => (
              <ComponentLine key={c.indicatorKey} component={c} showName={d.components.length > 1} />
            ))}
          </li>
        ))}
      </ul>
    </div>
  )
}

interface CurrentThemePanelProps {
  simulator: SimulatorPayload
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey: (key: string) => void
}

/** 최신 지표의 변화가 섹터·테마에 주는 영향과 그 근거 */
export function CurrentThemePanel({
  simulator,
  onOpenHelp,
  onSelectChartKey,
}: CurrentThemePanelProps) {
  const shocks = useMemo(
    () => Object.fromEntries(simulator.drivers.map((d) => [d.id, d.effectiveShock])),
    [simulator]
  )
  return (
    <ThemeImpactPanel
      title="섹터 · 테마: 최근 변화가 주는 영향"
      sub="예상 방향과 실제 1D 등락 비교"
      description="주가 전망이 아닌 거시 여건 민감도 점수입니다. 지표의 최근 변화로 계산하며, 실제 1D와는 ETF와 날짜가 같은 일간 원인만으로 비교합니다."
      simulator={simulator}
      shocks={shocks}
      live
      onOpenHelp={onOpenHelp}
      onSelectChartKey={onSelectChartKey}
    >
      <CauseSummary drivers={simulator.drivers} />
    </ThemeImpactPanel>
  )
}
