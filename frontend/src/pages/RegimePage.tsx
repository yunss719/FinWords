import { useRef } from 'react'
import { ArrowRight } from 'lucide-react'
import { AuxiliaryIndicatorsCard } from '@/components/dashboard/AuxiliaryIndicatorsCard'
import {
  ConsoleRibbon,
  ribbonAction,
  ribbonActionPrimary,
} from '@/components/dashboard/ConsoleRibbon'
import { GlobalIndicesCard } from '@/components/dashboard/GlobalIndicesCard'
import { IndicatorCard } from '@/components/dashboard/IndicatorCard'
import { ReactionStatusList } from '@/components/dashboard/ReactionStatusList'
import { RegimeBanner } from '@/components/dashboard/RegimeBanner'
import { SectionTitle } from '@/components/dashboard/SectionTitle'
import { CurrentThemePanel } from '@/components/dashboard/CurrentThemePanel'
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
    .filter((r) => r.signal === 'RISK' || r.signal === 'WARNING')
    .sort((a, b) => Number(b.signal === 'RISK') - Number(a.signal === 'RISK'))
    .map((r) => FACTOR_LABELS[r.id] ?? r.label)
  return `${regime.title} — ${
    burdens.length ? `${burdens.join('·')} 부담 구간` : '위험 기준을 넘은 축이 없습니다'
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

      {/* 윗줄은 매일 바뀌는 시장 지표 4개, 아랫줄은 월간 실물 지표 3개 */}
      <section className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-12">
        {overview.coreIndicators.map((item, i) => (
          <IndicatorCard
            key={item.key}
            className={i < 4 ? 'lg:col-span-3' : 'lg:col-span-4'}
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
            <ReactionStatusList
              reactions={simulator.reactions}
              onOpenHelp={onOpenHelp}
              onSelectChartKey={selectAndReveal}
            />
          </section>

          <CurrentThemePanel
            simulator={simulator}
            onOpenHelp={onOpenHelp}
            onSelectChartKey={selectAndReveal}
          />
        </>
      )}

      <section className="flex flex-col gap-4">
        <div ref={chartRef} className="min-w-0 scroll-my-4">
          <TrendChartCard
            history={history}
            loading={historyLoading}
            range={range}
            onRangeChange={onRangeChange}
          />
        </div>
        <div className="min-w-0">
          <AuxiliaryIndicatorsCard
            items={overview.auxiliaryIndicators}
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
