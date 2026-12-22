import { IndicatorMeta } from '@/components/dashboard/IndicatorMeta'
import { HelpButton, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { fmtSigned } from '@/lib/macroEngine'
import type { Scores } from '@/lib/macroEngine'
import { cn } from '@/lib/utils'
import type { CoupledReaction, IndicatorHelp } from '@/types/macro'

type Hint = { pos: string; neg: string }

/** 가정한 변화가 만드는 방향 */
const CHANGE_HINTS: Record<string, Hint> = {
  LIQUIDITY: { pos: '자금 풍부 · 위험자산 우호', neg: '돈줄 축소 · 증시 부담' },
  REAL_YIELD: { pos: '할인율 상승 · 성장주 부담', neg: '할인율 하락 · 성장주 우호' },
  INFLATION: { pos: '인플레 압력 · 금리인하 지연', neg: '물가 안정 · 완화 여력' },
  USD_FX: { pos: '강달러 · 한국/신흥국 수급 부담', neg: '약달러 · 외국인 유입 우호' },
  CREDIT_RISK: { pos: '부도·신용 경색 경계 확대', neg: '신용시장 안정 유지' },
  RISK_APPETITE: { pos: '경기 확장 기대 · 위험선호', neg: '안전자산(금·국채) 선호' },
}

/** 실제 값이 최근 1년 범위에서 놓인 위치 */
const LEVEL_HINTS: Record<string, Hint> = {
  LIQUIDITY: {
    pos: '1년 중 자금 여건이 느슨한 편 · 위험자산 우호',
    neg: '1년 중 자금 여건이 빡빡한 편 · 증시 부담',
  },
  REAL_YIELD: { pos: '1년 중 높은 편 · 성장주 부담', neg: '1년 중 낮은 편 · 성장주 우호' },
  INFLATION: { pos: '1년 중 높은 편 · 금리인하 지연', neg: '1년 중 낮은 편 · 완화 여력' },
  USD_FX: { pos: '1년 중 강달러 · 한국/신흥국 부담', neg: '1년 중 약달러 · 외국인 유입 우호' },
  CREDIT_RISK: { pos: '1년 중 스프레드가 넓은 편 · 경계', neg: '1년 중 스프레드가 좁은 편 · 안정' },
  RISK_APPETITE: { pos: '1년 중 높은 편 · 경기 확장 기대', neg: '1년 중 낮은 편 · 안전자산 선호' },
}

const MODES = {
  change: { hints: CHANGE_HINTS, neutral: 15, title: '현행 대비 반응 강도 (-100 ~ +100)' },
  level: { hints: LEVEL_HINTS, neutral: 30, title: '최근 1년 범위 내 위치 (-100 ~ +100)' },
}

/** 부담 방향이면 'risk', 우호 방향이면 'good' */
export function reactionTone(r: CoupledReaction, score: number, mode: keyof typeof MODES) {
  const { neutral } = MODES[mode]
  if (Math.abs(score) <= neutral) return 'neutral'
  return score > 0 === r.higherIsRisk ? 'risk' : 'good'
}

const SEGMENT = {
  risk: 'bg-rose-600 dark:bg-rose-500 shadow-[0_0_5px_rgba(225,29,72,0.45)]',
  good: 'bg-emerald-600 dark:bg-emerald-500 shadow-[0_0_5px_rgba(5,150,105,0.45)]',
  neutral: 'bg-slate-500',
}
const TEXT = {
  risk: 'text-rose-700 dark:text-rose-400',
  good: 'text-emerald-700 dark:text-emerald-400',
  neutral: 'text-muted-foreground',
}

interface ReactionMetersProps {
  reactions: CoupledReaction[]
  scores: Scores
  mode: keyof typeof MODES
  className?: string
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey?: (key: string) => void
}

/** 16칸 LED 미터 (읽기 전용) */
export function ReactionMeters({
  reactions,
  scores,
  mode,
  className,
  onOpenHelp,
  onSelectChartKey,
}: ReactionMetersProps) {
  const { hints, title } = MODES[mode]
  return (
    <div className={className}>
      {reactions.map((r) => {
        const val = scores[r.id] ?? 0
        const tone = reactionTone(r, val, mode)
        const litIndex = Math.round(((val + 100) / 200) * 16)
        const hint =
          tone === 'neutral'
            ? '평소 범위 내 중립'
            : val > 0
              ? (hints[r.id]?.pos ?? r.highLabel)
              : (hints[r.id]?.neg ?? r.lowLabel)

        return (
          <div key={r.id} className="flex min-w-0 flex-col gap-1">
            <div className="flex flex-wrap items-center justify-between gap-x-2 gap-y-0.5">
              <div className="flex min-w-0 items-center gap-1.5">
                <SelectableLabel
                  label={r.label}
                  onSelect={onSelectChartKey && (() => onSelectChartKey(r.indicatorKey))}
                />
                <HelpButton label={r.label} onClick={() => onOpenHelp(r.help)} />
              </div>
              <div className="ml-auto flex shrink-0 items-center gap-2">
                <IndicatorMeta
                  value={r.formattedValue}
                  changeLabel={r.changeLabel}
                  indicatorKey={r.indicatorKey}
                  asOfDate={r.asOfDate}
                />
                <span
                  title={title}
                  className={cn(
                    'bg-secondary min-w-10 rounded px-1.5 py-0.5 text-center text-xs font-bold tabular-nums',
                    TEXT[tone]
                  )}
                >
                  {fmtSigned(val)}
                </span>
              </div>
            </div>

            <div
              role="meter"
              aria-label={r.label}
              aria-valuemin={-100}
              aria-valuemax={100}
              aria-valuenow={Math.round(val)}
              aria-valuetext={hint}
              className="bg-secondary grid h-3.5 grid-cols-16 gap-0.5 rounded-md border p-0.5"
            >
              {Array.from({ length: 16 }).map((_, idx) => {
                const on = val >= 0 ? idx >= 8 && idx < litIndex : idx < 8 && idx >= litIndex
                return (
                  <div
                    key={idx}
                    className={cn(
                      'rounded-[2px] transition-colors duration-200',
                      on ? SEGMENT[tone] : 'bg-slate-200 dark:bg-slate-800'
                    )}
                  />
                )
              })}
            </div>

            <div className="text-muted-foreground flex flex-wrap justify-between gap-x-2 text-[11px]">
              <span className="text-foreground/80 font-medium">{hint}</span>
              <span className="ml-auto">
                {r.lowLabel} ↔ {r.highLabel}
              </span>
            </div>
          </div>
        )
      })}
    </div>
  )
}
