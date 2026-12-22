import { useMemo, useRef } from 'react'
import { ArrowRight } from 'lucide-react'
import {
  ConsoleRibbon,
  ribbonAction,
  ribbonActionPrimary,
} from '@/components/dashboard/ConsoleRibbon'
import { GlobalIndicesCard } from '@/components/dashboard/GlobalIndicesCard'
import { IndicatorCard } from '@/components/dashboard/IndicatorCard'
import { ReactionMeters, reactionTone } from '@/components/dashboard/ReactionMeters'
import { RegimeBanner } from '@/components/dashboard/RegimeBanner'
import { RiskSignalsCard } from '@/components/dashboard/RiskSignalsCard'
import { SectionTitle } from '@/components/dashboard/SectionTitle'
import { ThemeImpactPanel } from '@/components/dashboard/ThemeImpactPanel'
import { TrendChartCard } from '@/components/dashboard/TrendChartCard'
import { formatAsOfSummary, summarizeAsOf } from '@/lib/asOf'
import { FACTOR_LABELS } from '@/lib/macroEngine'
import { cn } from '@/lib/utils'
import { ROUTE_HREF } from '@/lib/useRoute'
import type { HistoryResponse, IndicatorHelp, MarketOverviewResponse } from '@/types/macro'

interface RegimePageProps {
  overview: MarketOverviewResponse
  history: HistoryResponse | null
  historyLoading: boolean
  range: string
  onRangeChange: (range: string) => void
  selectedKey: string
  onSelectKey: (key: string) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

function buildHeadline({ regime, simulator }: MarketOverviewResponse): string {
  const burdens = (simulator?.reactions ?? [])
    .filter((r) => reactionTone(r, r.liveLevel, 'level') === 'risk')
    .sort((a, b) => Math.abs(b.liveLevel) - Math.abs(a.liveLevel))
    .slice(0, 3)
    .map((r) => FACTOR_LABELS[r.id] ?? r.label)
  return `${regime.title} — ${
    burdens.length
      ? `${burdens.join('·')} 부담이 최근 1년 중 큰 편입니다`
      : '주요 부담 요인은 최근 1년 평소 범위입니다'
  }`
}

export function RegimePage({
  overview,
  history,
  historyLoading,
  range,
  onRangeChange,
  selectedKey,
  onSelectKey,
  onOpenHelp,
}: RegimePageProps) {
  const chartRef = useRef<HTMLDivElement>(null)
  const { simulator } = overview

  const liveLevels = useMemo(
    () => Object.fromEntries((simulator?.reactions ?? []).map((r) => [r.id, r.liveLevel])),
    [simulator]
  )
  const liveShocks = useMemo(
    () => Object.fromEntries((simulator?.drivers ?? []).map((d) => [d.id, d.liveShock])),
    [simulator]
  )

  // 차트가 화면 밖에 있으면 고른 지표가 바뀐 것을 볼 수 있게 이동합니다.
  const selectAndReveal = (key: string) => {
    onSelectKey(key)
    chartRef.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }

  return (
    <>
      <section className="overflow-hidden rounded-xl border shadow-sm">
        <ConsoleRibbon
          eyebrow="현재 국면 · 최신 지표 기준"
          headline={buildHeadline(overview)}
          meta={formatAsOfSummary(summarizeAsOf(overview))}
          actions={
            <a href={ROUTE_HREF.simulator} className={cn(ribbonAction, ribbonActionPrimary)}>
              시뮬레이터로 가정해 보기
              <ArrowRight />
            </a>
          }
        />
      </section>

      <section className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {overview.coreIndicators.map((item) => (
          <IndicatorCard
            key={item.key}
            item={item}
            selected={selectedKey === item.key}
            onSelect={selectAndReveal}
            onOpenHelp={onOpenHelp}
          />
        ))}
      </section>

      <RegimeBanner regime={overview.regime} />

      {simulator && (
        <>
          <section className="bg-card flex flex-col gap-4 rounded-xl border p-4 shadow-xs">
            <div className="border-b pb-2.5">
              <SectionTitle title="현재 연쇄 반응 상태" sub="실제 값이 최근 1년 범위에서 놓인 위치" />
              <p className="text-muted-foreground mt-1 text-xs">
                절대적인 위기 수준이 아니라 1년 안에서의 상대 위치입니다. 초록은 증시에 우호, 빨강은
                부담 방향입니다.
              </p>
            </div>
            <ReactionMeters
              reactions={simulator.reactions}
              scores={liveLevels}
              mode="level"
              className="grid grid-cols-1 gap-x-8 gap-y-4 lg:grid-cols-2"
              onOpenHelp={onOpenHelp}
              onSelectChartKey={selectAndReveal}
            />
          </section>

          <ThemeImpactPanel
            title="섹터 · 테마 현황"
            sub="예상 방향과 실제 1D 등락 비교"
            description="예상 방향은 금리·유가·관세·고용·VIX의 직전 발표 대비 변화로 계산합니다."
            simulator={simulator}
            shocks={liveShocks}
            compareActual
            onOpenHelp={onOpenHelp}
            onSelectChartKey={selectAndReveal}
          />
        </>
      )}

      <section className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div ref={chartRef} className="min-w-0 scroll-my-4 lg:col-span-7">
          <TrendChartCard
            history={history}
            loading={historyLoading}
            range={range}
            onRangeChange={onRangeChange}
          />
        </div>
        <div className="min-w-0 lg:col-span-5">
          <RiskSignalsCard
            items={overview.riskSignals}
            selectedKey={selectedKey}
            onSelect={selectAndReveal}
            onOpenHelp={onOpenHelp}
          />
        </div>
      </section>

      <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <GlobalIndicesCard
          title="주요 글로벌 지수"
          description="미국 · 한국 · 반도체 대표 지수 추세"
          items={overview.globalIndices}
          onSelect={selectAndReveal}
          onOpenHelp={onOpenHelp}
        />
        <GlobalIndicesCard
          title="환율 · 원자재 · 시장 폭"
          description="자금 흐름(Risk-On / Off) 및 관세 민감 프록시"
          items={overview.macroFxCommodities}
          onSelect={selectAndReveal}
          onOpenHelp={onOpenHelp}
        />
      </section>
    </>
  )
}
