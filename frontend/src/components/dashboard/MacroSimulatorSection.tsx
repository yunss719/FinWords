import { useEffect, useMemo, useState } from 'react'
import { HelpCircle, RotateCcw } from 'lucide-react'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'
import type { IndicatorHelp, SimulatorPayload } from '@/types/macro'

interface MacroSimulatorSectionProps {
  simulator: SimulatorPayload
  onOpenHelp: (help: IndicatorHelp) => void
  onSelectChartKey: (key: string) => void
}

function clamp(v: number, min: number, max: number) {
  return Math.max(min, Math.min(max, v))
}

function fmtSigned(v: number) {
  const n = Math.round(v)
  return `${n > 0 ? '+' : ''}${n}`
}

const FACTOR_LABELS: Record<string, string> = {
  POLICY_RATE: '금리',
  OIL_SUPPLY: '유가',
  TRADE_TARIFF: '관세',
  LABOR_STRESS: '고용둔화',
  MARKET_FEAR: '공포(VIX)',
  LIQUIDITY: '유동성',
  REAL_YIELD: '실질금리',
  INFLATION: '물가',
  USD_FX: '달러',
  CREDIT_RISK: '신용',
  RISK_APPETITE: '위험선호',
}

const REACTION_HINTS: Record<string, { pos: string; neg: string }> = {
  LIQUIDITY: { pos: '자금 풍부 · 위험자산 우호', neg: '돈줄 축소 · 증시 부담' },
  REAL_YIELD: { pos: '할인율 상승 · 성장주 부담', neg: '할인율 하락 · 성장주 우호' },
  INFLATION: { pos: '인플레 압력 · 금리인하 지연', neg: '물가 안정 · 완화 여력' },
  USD_FX: { pos: '강달러 · 한국/신흥국 수급 부담', neg: '약달러 · 외국인 유입 우호' },
  CREDIT_RISK: { pos: '부도·신용 경색 경계 확대', neg: '신용시장 안정 유지' },
  RISK_APPETITE: { pos: '경기 확장 기대 · 위험선호', neg: '안전자산(금·국채) 선호' },
}

export function MacroSimulatorSection({
  simulator,
  onOpenHelp,
  onSelectChartKey,
}: MacroSimulatorSectionProps) {
  const liveInitial = useMemo(() => {
    const map: Record<string, number> = {}
    for (const d of simulator.drivers) {
      map[d.id] = d.liveShock
    }
    return map
  }, [simulator.drivers])

  const [shocks, setShocks] = useState<Record<string, number>>(liveInitial)
  const [activePreset, setActivePreset] = useState<string>('LIVE')
  const [themeTab, setThemeTab] = useState<'THEME' | 'GICS'>('THEME')

  useEffect(() => {
    if (activePreset === 'LIVE') {
      setShocks(liveInitial)
    }
  }, [liveInitial, activePreset])

  const reactionScores = useMemo(() => {
    const out: Record<string, number> = {}
    for (const r of simulator.reactions) {
      let sum = 0
      for (const [driverId, w] of Object.entries(r.weights)) {
        sum += (shocks[driverId] ?? 0) * w
      }
      out[r.id] = clamp(sum, -100, 100)
    }
    return out
  }, [simulator.reactions, shocks])

  const combinedState = useMemo(
    () => ({ ...shocks, ...reactionScores }),
    [shocks, reactionScores]
  )

  const scoredThemes = useMemo(() => {
    return simulator.themes
      .filter((t) => t.group === themeTab)
      .map((item) => {
        let sum = 0
        let topFactor = '중립 구간'
        let topAbs = 0
        for (const [key, weight] of Object.entries(item.weights)) {
          const contrib = (combinedState[key] ?? 0) * weight
          sum += contrib
          if (Math.abs(contrib) > topAbs) {
            topAbs = Math.abs(contrib)
            const name = FACTOR_LABELS[key] ?? key
            topFactor = `${name} ${contrib > 0 ? '우호' : '부담'}`
          }
        }
        const score = clamp(sum / 1.5, -100, 100)
        return {
          ...item,
          score,
          topFactor: topAbs >= 8 ? topFactor : '중립 구간',
        }
      })
      .sort((a, b) => b.score - a.score)
  }, [simulator.themes, themeTab, combinedState])

  const handleResetLive = () => {
    setShocks(liveInitial)
    setActivePreset('LIVE')
  }

  const handlePreset = (presetId: string, presetShocks: Record<string, number>) => {
    setShocks(presetShocks)
    setActivePreset(presetId)
  }

  const handleSliderChange = (id: string, value: number) => {
    setActivePreset('CUSTOM')
    setShocks((prev) => ({ ...prev, [id]: value }))
  }

  // 상단 딥 네이비 리본 결론 한 줄 생성
  const mainDriver = useMemo(() => {
    return [...simulator.drivers].sort(
      (a, b) => Math.abs(shocks[b.id] ?? 0) - Math.abs(shocks[a.id] ?? 0)
    )[0]
  }, [simulator.drivers, shocks])

  const mainVal = mainDriver ? (shocks[mainDriver.id] ?? 0) : 0
  const topPos = scoredThemes.filter((t) => t.score >= 14).slice(0, 2)
  const topNeg = scoredThemes.filter((t) => t.score <= -14).slice(-2).reverse()

  const headline =
    !mainDriver || Math.abs(mainVal) < 15
      ? '현재 주요 거시 지표가 중립 범위에서 균형을 유지하고 있습니다.'
      : `${FACTOR_LABELS[mainDriver.id] ?? mainDriver.label} ${
          mainVal > 0 ? mainDriver.highLabel : mainDriver.lowLabel
        } 흐름 → ${
          topPos.length ? `${topPos.map((x) => x.name).join('·')} 우호` : '방어적 흐름'
        }${topNeg.length ? `, ${topNeg.map((x) => x.name).join('·')} 부담` : ''}`

  const statusChip =
    !mainDriver || Math.abs(mainVal) < 15
      ? 'NEUTRAL · BALANCED'
      : `${FACTOR_LABELS[mainDriver.id] ?? mainDriver.id} ${fmtSigned(mainVal)} · 물가 ${fmtSigned(
          reactionScores.INFLATION ?? 0
        )}`

  return (
    <section className="bg-card overflow-hidden rounded-xl border shadow-sm">
      {/* Top Deep Navy Ribbon (I Color × H Console Indicator) */}
      <div className="bg-gradient-to-r from-[#0f172a] via-[#172554] to-[#1e3a8a] px-5 py-4 text-slate-50">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-col gap-1">
            <div className="flex items-center gap-2">
              <span className="size-2.5 rounded-full bg-sky-400 shadow-[0_0_0_3px_rgba(56,189,248,0.25),0_0_10px_#38bdf8]" />
              <span className="font-mono text-[11px] font-bold tracking-wider text-blue-200 uppercase">
                MACRO CONSOLE · {activePreset === 'LIVE' ? 'LIVE SYNC' : 'SIMULATION'}
              </span>
            </div>
            <h2 className="text-base font-bold tracking-tight text-white sm:text-lg">{headline}</h2>
          </div>
          <span className="rounded-md border border-blue-300/30 bg-white/10 px-3 py-1.5 font-mono text-xs font-bold text-sky-100 tabular-nums">
            {statusChip}
          </span>
        </div>
      </div>

      {/* Scenario Presets Toolbar */}
      <div className="bg-card flex flex-wrap items-center justify-between gap-2 border-b px-5 py-3">
        <div className="flex flex-wrap items-center gap-1.5">
          <Button
            variant={activePreset === 'LIVE' ? 'default' : 'outline'}
            size="sm"
            onClick={handleResetLive}
          >
            <RotateCcw data-icon="inline-start" />
            최신 지표
          </Button>
          {simulator.presets.map((preset) => (
            <Button
              key={preset.id}
              variant={activePreset === preset.id ? 'default' : 'outline'}
              size="sm"
              onClick={() => handlePreset(preset.id, preset.shocks)}
              title={preset.description}
            >
              {preset.label}
            </Button>
          ))}
        </div>
        <span className="text-muted-foreground text-[11px]">
          각 지표 옆 <strong>?</strong> 버튼에서 개념·인과관계 도움말 확인
        </span>
      </div>

      {/* Console Body */}
      <div className="bg-background/60 flex flex-col gap-4 p-4 sm:p-5">
        {/* 1. Input Faders + 2. Coupled 16-Seg LED Meters */}
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          {/* ① Input Faders */}
          <div className="bg-card flex flex-col gap-4 rounded-xl border p-4 shadow-xs">
            <div className="flex items-center justify-between border-b pb-2.5">
              <span className="font-mono text-xs font-extrabold tracking-wide uppercase">
                ① INPUT FADERS · 원인 막대
              </span>
              <span className="rounded border border-blue-200 bg-blue-50 px-2 py-0.5 text-[10px] font-bold text-blue-700 dark:border-blue-900/60 dark:bg-blue-950/50 dark:text-blue-300">
                SLIDE TO SIMULATE
              </span>
            </div>

            <div className="flex flex-col gap-4">
              {simulator.drivers.map((driver) => {
                const val = shocks[driver.id] ?? 0
                return (
                  <div key={driver.id} className="flex flex-col gap-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex min-w-0 items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => onSelectChartKey(driver.indicatorKey)}
                          className="truncate text-left text-xs font-bold hover:underline"
                        >
                          {driver.label}
                        </button>
                        <button
                          type="button"
                          onClick={() => onOpenHelp(driver.help)}
                          aria-label={`${driver.label} 도움말`}
                          className="text-muted-foreground hover:text-primary inline-flex shrink-0 items-center"
                        >
                          <HelpCircle className="size-3.5" />
                        </button>
                      </div>
                      <div className="flex shrink-0 items-center gap-2 font-mono text-xs tabular-nums">
                        <span className="text-muted-foreground text-[11px]">
                          {driver.formattedValue} ({driver.changeLabel})
                        </span>
                        <span className="text-primary font-extrabold">{fmtSigned(val)}</span>
                      </div>
                    </div>

                    <input
                      type="range"
                      min={-100}
                      max={100}
                      value={val}
                      onChange={(e) => handleSliderChange(driver.id, Number(e.target.value))}
                      className="tactile-range"
                    />

                    <div className="text-muted-foreground flex justify-between text-[10px]">
                      <span>{driver.lowLabel}</span>
                      <span>중립</span>
                      <span>{driver.highLabel}</span>
                    </div>
                  </div>
                )
              })}
            </div>
          </div>

          {/* ② Coupled 16-Seg LED Meters */}
          <div className="bg-card flex flex-col gap-4 rounded-xl border p-4 shadow-xs">
            <div className="flex items-center justify-between border-b pb-2.5">
              <span className="font-mono text-xs font-extrabold tracking-wide uppercase">
                ② COUPLED METERS · 연쇄 반응
              </span>
              <span className="bg-secondary text-secondary-foreground rounded border px-2 py-0.5 font-mono text-[10px] font-bold">
                16-SEG LED
              </span>
            </div>

            <div className="flex flex-col gap-3.5">
              {simulator.reactions.map((r) => {
                const val = reactionScores[r.id] ?? 0
                const isRisk = r.higherIsRisk ? val > 15 : val < -15
                const isGood = r.higherIsRisk ? val < -15 : val > 15
                const segColor = isRisk
                  ? 'bg-rose-600 dark:bg-rose-500 shadow-[0_0_5px_rgba(225,29,72,0.45)]'
                  : isGood
                    ? 'bg-emerald-600 dark:bg-emerald-500 shadow-[0_0_5px_rgba(5,150,105,0.45)]'
                    : 'bg-slate-500'
                const textColor = isRisk
                  ? 'text-rose-600 dark:text-rose-400'
                  : isGood
                    ? 'text-emerald-600 dark:text-emerald-400'
                    : 'text-muted-foreground'

                const litIndex = Math.round(((val + 100) / 200) * 16)
                const hintPair = REACTION_HINTS[r.id]
                const hintText =
                  val > 12
                    ? (hintPair?.pos ?? r.highLabel)
                    : val < -12
                      ? (hintPair?.neg ?? r.lowLabel)
                      : '평소 범위 내 중립'

                return (
                  <div key={r.id} className="flex flex-col gap-1">
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex min-w-0 items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => onSelectChartKey(r.indicatorKey)}
                          className="truncate text-left text-xs font-bold hover:underline"
                        >
                          {r.label}
                        </button>
                        <button
                          type="button"
                          onClick={() => onOpenHelp(r.help)}
                          aria-label={`${r.label} 도움말`}
                          className="text-muted-foreground hover:text-primary inline-flex shrink-0 items-center"
                        >
                          <HelpCircle className="size-3.5" />
                        </button>
                      </div>
                      <div className="flex shrink-0 items-center gap-2 font-mono text-xs tabular-nums">
                        <span className="text-muted-foreground text-[11px]">실제 {r.formattedValue}</span>
                        <span className={cn('font-extrabold', textColor)}>{fmtSigned(val)}</span>
                      </div>
                    </div>

                    {/* 16-Segment LED Bar */}
                    <div className="bg-secondary grid h-3.5 grid-cols-16 gap-0.5 rounded-md border p-0.5">
                      {Array.from({ length: 16 }).map((_, idx) => {
                        const on = val >= 0 ? idx >= 8 && idx < litIndex : idx < 8 && idx >= litIndex
                        return (
                          <div
                            key={idx}
                            className={cn(
                              'rounded-[2px] transition-colors duration-200',
                              on ? segColor : 'bg-slate-200 dark:bg-slate-800'
                            )}
                          />
                        )
                      })}
                    </div>

                    <div className="text-muted-foreground flex justify-between text-[10.5px]">
                      <span>{hintText}</span>
                      <span className="text-[10px]">
                        {r.lowLabel} ↔ {r.highLabel}
                      </span>
                    </div>
                  </div>
                )
              })}
            </div>
          </div>
        </div>

        {/* ③ Theme & Sector Impact Panel */}
        <div className="bg-card flex flex-col gap-3 rounded-xl border p-4 shadow-xs">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <span className="font-mono text-xs font-extrabold tracking-wide uppercase">
                ③ THEME &amp; SECTOR IMPACT · 연쇄 파급 vs 실제 ETF (1D)
              </span>
              <p className="text-muted-foreground mt-0.5 text-[11px]">
                상단 컬러 바(초록 우호 · 빨강 부담)로 방향을 구분하고 실제 당일 등락률과 대조합니다.
              </p>
            </div>
            <div className="bg-secondary inline-flex items-center gap-0.5 rounded-lg border p-0.5">
              <button
                type="button"
                onClick={() => setThemeTab('THEME')}
                className={cn(
                  'rounded-md px-3 py-1 text-xs font-bold transition-colors',
                  themeTab === 'THEME'
                    ? 'bg-slate-900 text-white dark:bg-blue-600'
                    : 'text-muted-foreground hover:text-foreground'
                )}
              >
                핵심 테마 (14)
              </button>
              <button
                type="button"
                onClick={() => setThemeTab('GICS')}
                className={cn(
                  'rounded-md px-3 py-1 text-xs font-bold transition-colors',
                  themeTab === 'GICS'
                    ? 'bg-slate-900 text-white dark:bg-blue-600'
                    : 'text-muted-foreground hover:text-foreground'
                )}
              >
                GICS 섹터 (11)
              </button>
            </div>
          </div>

          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
            {scoredThemes.map((item) => {
              const isPos = item.score >= 14
              const isNeg = item.score <= -14
              const pct = 50 + item.score / 2
              const actualUp = item.change1DPct >= 0

              return (
                <div
                  key={item.id}
                  className={cn(
                    'flex flex-col gap-2 rounded-lg border border-t-[3px] p-3 transition-colors',
                    isPos
                      ? 'border-emerald-200 border-t-emerald-600 bg-emerald-50/60 dark:border-emerald-900/50 dark:border-t-emerald-500 dark:bg-emerald-950/20'
                      : isNeg
                        ? 'border-rose-200 border-t-rose-600 bg-rose-50/60 dark:border-rose-900/50 dark:border-t-rose-500 dark:bg-rose-950/20'
                        : 'bg-secondary/40 border-t-slate-400 dark:border-t-slate-500'
                  )}
                >
                  <div className="flex items-center justify-between gap-1">
                    <div className="flex min-w-0 items-center gap-1">
                      <button
                        type="button"
                        onClick={() => onSelectChartKey(item.ticker)}
                        className="truncate text-xs font-bold hover:underline"
                      >
                        {item.name}
                      </button>
                      <button
                        type="button"
                        onClick={() => onOpenHelp(item.help)}
                        aria-label={`${item.name} 도움말`}
                        className="text-muted-foreground hover:text-primary inline-flex shrink-0 items-center"
                      >
                        <HelpCircle className="size-3.5" />
                      </button>
                    </div>
                    <Badge variant={isPos ? 'positive' : isNeg ? 'risk' : 'secondary'}>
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
                      style={{
                        left: `${Math.min(50, pct)}%`,
                        width: `${Math.abs(pct - 50)}%`,
                      }}
                    />
                  </div>

                  <div className="flex items-center justify-between text-[11px]">
                    <span className="text-muted-foreground font-mono">{item.ticker}</span>
                    <span
                      className={cn(
                        'font-bold tabular-nums',
                        actualUp
                          ? 'text-emerald-700 dark:text-emerald-400'
                          : 'text-rose-700 dark:text-rose-400'
                      )}
                    >
                      실제 {item.change1DLabel}
                    </span>
                  </div>

                  <div className="text-muted-foreground flex items-center justify-between text-[10px]">
                    <span className="truncate">{item.topFactor}</span>
                    <span className="shrink-0 font-mono tabular-nums">
                      MA20 {item.ma20GapPct >= 0 ? '+' : ''}
                      {item.ma20GapPct.toFixed(1)}%
                    </span>
                  </div>
                </div>
              )
            })}
          </div>
        </div>
      </div>
    </section>
  )
}
