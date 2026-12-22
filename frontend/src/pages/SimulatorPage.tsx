import { useMemo } from 'react'
import { ArrowLeft, CalendarDays, RotateCcw } from 'lucide-react'
import { ConsoleRibbon, ribbonAction } from '@/components/dashboard/ConsoleRibbon'
import { ReactionMeters } from '@/components/dashboard/ReactionMeters'
import { SectionTitle } from '@/components/dashboard/SectionTitle'
import { StepSlider } from '@/components/dashboard/StepSlider'
import { ThemeImpactPanel } from '@/components/dashboard/ThemeImpactPanel'
import { Button } from '@/components/ui/button'
import { formatAsOfSummary } from '@/lib/asOf'
import type { AsOfSummary } from '@/lib/asOf'
import { FACTOR_LABELS, THEME_THRESHOLD, computeReactions, scoreThemes } from '@/lib/macroEngine'
import {
  STEP_SCALES,
  ZERO_STEPS,
  presetSteps,
  sameSteps,
  stepBadge,
  toShockScores,
} from '@/lib/simulatorSteps'
import type { StepValues } from '@/lib/simulatorSteps'
import { ROUTE_HREF } from '@/lib/useRoute'
import type { IndicatorHelp, SimulatorPayload } from '@/types/macro'

interface SimulatorPageProps {
  simulator: SimulatorPayload
  asOf: AsOfSummary
  steps: StepValues
  onStepsChange: (steps: StepValues) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

function buildHeadline(
  simulator: SimulatorPayload,
  steps: StepValues,
  shocks: Record<string, number>
): string {
  const moved = Object.keys(STEP_SCALES)
    .filter((id) => steps[id])
    .sort((a, b) => Math.abs(shocks[b]) - Math.abs(shocks[a]))
  if (!moved.length) return '모든 변수가 현행 그대로입니다. 시나리오를 고르거나 막대를 움직여 보세요.'

  const [main, ...rest] = moved
  const themes = scoreThemes(simulator, shocks, 'THEME')
  const names = (list: typeof themes) => list.map((t) => t.name).join(', ')
  const pos = names(themes.filter((t) => t.score >= THEME_THRESHOLD).slice(0, 2))
  const neg = names(
    themes
      .filter((t) => t.score <= -THEME_THRESHOLD)
      .slice(-2)
      .reverse()
  )
  const effect = [pos && `${pos} 우호`, neg && `${neg} 부담`].filter(Boolean).join(' / ')
  return `${FACTOR_LABELS[main]} ${stepBadge(STEP_SCALES[main], steps[main])}${
    rest.length ? ` 외 ${rest.length}개 변수` : ''
  } → ${effect || '테마별 영향은 중립 범위'}`
}

export function SimulatorPage({
  simulator,
  asOf,
  steps,
  onStepsChange,
  onOpenHelp,
}: SimulatorPageProps) {
  const shocks = useMemo(() => toShockScores(steps), [steps])
  const reactionScores = useMemo(
    () => computeReactions(simulator.reactions, shocks),
    [simulator.reactions, shocks]
  )
  const headline = useMemo(
    () => buildHeadline(simulator, steps, shocks),
    [simulator, steps, shocks]
  )
  const untouched = sameSteps(steps, ZERO_STEPS)
  const asOfText = formatAsOfSummary(asOf)

  return (
    <section className="bg-card overflow-hidden rounded-xl border shadow-sm">
      <ConsoleRibbon
        eyebrow="거시 콘솔 · 시뮬레이션"
        headline={headline}
        actions={
          <>
            <a href={ROUTE_HREF.regime} className={ribbonAction}>
              <ArrowLeft />
              현재 국면으로
            </a>
            <button
              type="button"
              disabled={untouched}
              onClick={() => onStepsChange(ZERO_STEPS)}
              className={ribbonAction}
            >
              <RotateCcw />
              동결/초기화(0)
            </button>
          </>
        }
      />

      {/* Scenario Presets Toolbar */}
      <div className="bg-card flex flex-wrap items-center justify-between gap-2 border-b px-5 py-3">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="mr-1 text-xs font-bold">시나리오</span>
          {simulator.presets.map((preset) => {
            const target = presetSteps(preset)
            const active = sameSteps(steps, target)
            return (
              <Button
                key={preset.id}
                variant={active ? 'default' : 'outline'}
                size="sm"
                aria-pressed={active}
                onClick={() => onStepsChange(target)}
                title={preset.description}
              >
                {preset.label}
              </Button>
            )
          })}
        </div>
        {asOfText && (
          <span className="text-muted-foreground flex flex-wrap items-center gap-x-1.5 text-xs tabular-nums">
            <CalendarDays className="size-3.5" />
            {asOfText}
          </span>
        )}
      </div>

      {/* Console Body */}
      <div className="bg-background/60 flex flex-col gap-4 p-4 sm:p-5">
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          <div className="bg-card flex min-w-0 flex-col gap-4 rounded-xl border p-4 shadow-xs">
            <div className="border-b pb-2.5">
              <SectionTitle no="01" title="원인 막대" sub="현재 실제 값에서 얼마나 움직일지 선택" />
            </div>
            <div className="flex flex-col gap-5">
              {simulator.drivers.map((driver) => {
                const scale = STEP_SCALES[driver.id]
                return (
                  scale && (
                    <StepSlider
                      key={driver.id}
                      driver={driver}
                      scale={scale}
                      value={steps[driver.id] ?? 0}
                      onChange={(v) => onStepsChange({ ...steps, [driver.id]: v })}
                      onOpenHelp={onOpenHelp}
                    />
                  )
                )
              })}
            </div>
            <p className="text-muted-foreground mt-auto border-t pt-2.5 text-[11px]">
              금리는 기준금리 변화가 미 2년물에 그대로 반영된다고 단순화한 값입니다. 관세는 현행
              관세율 대비 변화 폭입니다.
            </p>
          </div>

          <div className="bg-card flex min-w-0 flex-col gap-4 rounded-xl border p-4 shadow-xs">
            <div className="border-b pb-2.5">
              <SectionTitle no="02" title="연쇄 반응" sub="가정에 따른 현행 대비 변화 방향" />
            </div>
            <ReactionMeters
              reactions={simulator.reactions}
              scores={reactionScores}
              mode="change"
              className="flex flex-1 flex-col justify-between gap-3.5"
              onOpenHelp={onOpenHelp}
            />
          </div>
        </div>

        <ThemeImpactPanel
          no="03"
          title="테마 · 섹터 파급"
          sub="가정에 따른 예상 영향"
          description="초록은 우호, 빨강은 부담입니다. 현재 1D는 가정과 무관한 실제 등락률입니다."
          simulator={simulator}
          shocks={shocks}
          onOpenHelp={onOpenHelp}
        />
      </div>
    </section>
  )
}
