import { AsOfDate, CachedBadge, Dot } from '@/components/dashboard/IndicatorMeta'
import { HelpButton } from '@/components/dashboard/SectionTitle'
import { cadenceOf } from '@/lib/asOf'
import { scaleRange, stepBadge, stepOption } from '@/lib/simulatorSteps'
import type { StepScale } from '@/lib/simulatorSteps'
import { cn } from '@/lib/utils'
import type { IndicatorHelp, SimulatorFactor } from '@/types/macro'

interface StepSliderProps {
  driver: SimulatorFactor
  scale: StepScale
  value: number
  onChange: (value: number) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

export function StepSlider({ driver, scale, value, onChange, onOpenHelp }: StepSliderProps) {
  const { min, max } = scaleRange(scale)
  const current = Number(driver.formattedValue.replace(/[^0-9.-]/g, ''))
  const badge = stepBadge(scale, value)
  const { detail } = stepOption(scale, value)
  const projected = scale.project(current, value)

  return (
    <div className="flex flex-col gap-1.5">
      <div className="flex flex-wrap items-center justify-between gap-x-2 gap-y-1">
        <div className="flex min-w-0 items-center gap-1.5">
          <label htmlFor={`step-${scale.id}`} className="truncate text-[13px] font-semibold">
            {scale.label}
          </label>
          <HelpButton label={scale.label} onClick={() => onOpenHelp(driver.help)} />
        </div>
        <span
          className={cn(
            'ml-auto rounded-md px-2 py-0.5 text-xs font-bold whitespace-nowrap tabular-nums',
            value === 0
              ? 'bg-secondary text-secondary-foreground'
              : 'bg-primary text-primary-foreground dark:bg-blue-600'
          )}
        >
          {badge}
        </span>
      </div>

      <div className="flex flex-wrap items-baseline justify-between gap-x-3 text-xs">
        <span className="inline-flex items-baseline gap-1.5 tabular-nums">
          <span className="text-muted-foreground">{scale.basis}</span>
          <span className="font-semibold">{scale.baselineText ?? driver.formattedValue}</span>
          <span aria-label="가정 후" className="text-muted-foreground">
            →
          </span>
          <span
            className={cn(
              'text-[13px] font-bold',
              value !== 0 && 'text-blue-700 dark:text-blue-300'
            )}
          >
            {projected}
          </span>
        </span>
        <span className="text-muted-foreground inline-flex items-baseline gap-1 text-[11px] tabular-nums">
          {scale.baselineText && (
            <>
              <span>불확실성 지수 {driver.formattedValue}</span>
              <Dot />
            </>
          )}
          <AsOfDate date={driver.asOfDate} cadence={cadenceOf(driver.changeLabel)} />
          <CachedBadge cached={driver.cached} fetchedAt={driver.fetchedAt} />
        </span>
      </div>

      <input
        id={`step-${scale.id}`}
        type="range"
        min={min}
        max={max}
        step={scale.step}
        value={value}
        aria-valuetext={`${badge}, ${scale.basis} ${projected}`}
        onChange={(e) => onChange(Number(e.target.value))}
        className="tactile-range"
      />

      {/* 눈금은 손잡이(19px) 중심이 멈추는 위치에 맞춥니다. */}
      <div aria-hidden className="relative mx-[10.5px] h-[22px]">
        {scale.options.map((o) => (
          <span
            key={o.value}
            style={{ left: `${((o.value - min) / (max - min)) * 100}%` }}
            className={cn(
              'absolute top-0 flex -translate-x-1/2 flex-col items-center text-[11px] leading-4 whitespace-nowrap tabular-nums',
              o.value === value ? 'text-foreground font-bold' : 'text-muted-foreground'
            )}
          >
            <span
              className={cn(
                'h-1.5',
                o.value === 0 ? 'bg-foreground w-0.5' : 'bg-muted-foreground/50 w-px'
              )}
            />
            <span className={cn(o.value % scale.majorEvery !== 0 && 'hidden sm:block')}>
              {scale.formatTick(o.value)}
            </span>
          </span>
        ))}
      </div>

      {detail && <p className="text-muted-foreground text-[11px] tabular-nums">{detail}</p>}
    </div>
  )
}
