import { Suspense, lazy, useRef } from 'react'
import { ArrowRight } from 'lucide-react'
import { AuxiliaryIndicatorsCard } from '@/components/dashboard/AuxiliaryIndicatorsCard'
import {
  ConsoleRibbon,
  ribbonAction,
  ribbonActionPrimary,
} from '@/components/dashboard/ConsoleRibbon'
import { GlobalIndicesCard } from '@/components/dashboard/GlobalIndicesCard'
import { GROUPED_KEYS, IndicatorGroups } from '@/components/dashboard/IndicatorGroups'
import { badgeVariant } from '@/components/dashboard/IndicatorMeta'
import { MarketStrip } from '@/components/dashboard/MarketStrip'
import { ReactionStatusList } from '@/components/dashboard/ReactionStatusList'
import { CurrentThemePanel } from '@/components/dashboard/CurrentThemePanel'
import { Badge } from '@/components/ui/badge'
import { ChunkBoundary } from '@/components/ui/error-notice'
import { Skeleton } from '@/components/ui/separator'
import { formatAsOfSummary, formatRefreshStatus, summarizeAsOf } from '@/lib/asOf'
import { cn } from '@/lib/utils'
import { ROUTE_HREF } from '@/lib/useRoute'
import type { HistoryResponse, IndicatorHelp, MarketOverviewResponse } from '@/types/macro'

/** 차트 라이브러리(recharts)가 커서 첫 화면과 따로 받습니다. */
const TrendChartCard = lazy(() =>
  import('@/components/dashboard/TrendChartCard').then((m) => ({ default: m.TrendChartCard }))
)

interface RegimePageProps {
  overview: MarketOverviewResponse
  history: HistoryResponse | null
  historyLoading: boolean
  historyError: string | null
  onRetryHistory: () => void
  range: string
  onRangeChange: (range: string) => void
  selectedKey: string
  onSelectKey: (key: string) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

/** 첫 화면 시장 스냅샷에 나오는 순서 */
const STRIP_KEYS = ['^GSPC', '^IXIC', '^SOX', '^KS11', 'KRW=X', '^VIX']

export function RegimePage({
  overview,
  history,
  historyLoading,
  historyError,
  onRetryHistory,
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

  const { regime } = overview
  const indicators = [...overview.coreIndicators, ...overview.auxiliaryIndicators]
  const all = [...indicators, ...overview.globalIndices, ...overview.macroFxCommodities]
  const strip = STRIP_KEYS.flatMap((key) => all.find((i) => i.key === key) ?? [])
  const auxiliary = indicators.filter(
    (i) => !GROUPED_KEYS.has(i.key) && !STRIP_KEYS.includes(i.key)
  )

  return (
    <>
      <section className="overflow-hidden rounded-xl border shadow-sm">
        <ConsoleRibbon
          eyebrow="현재 국면 · 최신 지표 기준"
          headline={regime.title}
          badge={
            <Badge
              variant={badgeVariant(regime.tone)}
              title={
                regime.code === 'INSUFFICIENT_DATA'
                  ? '판정에 쓰는 지표 중 실제로 수집한 비중 (가중치 기준)'
                  : `수집된 지표의 스트레스를 가중 평균한 값 (0 평온 ~ 100 위험) · 수집률 ${regime.coveragePct}%`
              }
            >
              {regime.code === 'INSUFFICIENT_DATA'
                ? `수집률 ${regime.coveragePct}%`
                : `스트레스 ${regime.riskScore}/100`}
            </Badge>
          }
          summary={regime.summary}
          chips={regime.keyDrivers}
          meta={[
            formatAsOfSummary(summarizeAsOf(overview)),
            overview.refresh.succeeded === 0 && formatRefreshStatus(overview.refresh),
          ]
            .filter(Boolean)
            .join(' · ')}
          actions={
            <a href={ROUTE_HREF.simulator} className={cn(ribbonAction, ribbonActionPrimary)}>
              시뮬레이터로 가정해 보기
              <ArrowRight />
            </a>
          }
        />
      </section>

      <MarketStrip items={strip} selectedKey={selectedKey} onSelect={selectAndReveal} />

      <IndicatorGroups
        items={indicators}
        selectedKey={selectedKey}
        onSelect={selectAndReveal}
        onOpenHelp={onOpenHelp}
      />

      <div ref={chartRef} className="min-w-0 scroll-my-4">
        <ChunkBoundary>
          <Suspense fallback={<Skeleton className="h-96 w-full rounded-xl" />}>
            <TrendChartCard
              history={history}
              loading={historyLoading}
              error={historyError}
              onRetry={onRetryHistory}
              range={range}
              onRangeChange={onRangeChange}
            />
          </Suspense>
        </ChunkBoundary>
      </div>

      {simulator && (
        <>
          <section className="bg-card flex flex-col gap-3 rounded-xl border p-4 shadow-xs">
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

      <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <GlobalIndicesCard
          title="주요 글로벌 지수"
          description="미국 · 한국 · 반도체 대표 지수 추세"
          items={overview.globalIndices}
          selectedKey={selectedKey}
          onSelect={selectAndReveal}
          onOpenHelp={onOpenHelp}
        />
        <GlobalIndicesCard
          title="환율 · 원자재 · 시장 폭"
          description="자금 흐름(Risk-On / Off) 및 관세 민감 프록시"
          items={overview.macroFxCommodities}
          selectedKey={selectedKey}
          onSelect={selectAndReveal}
          onOpenHelp={onOpenHelp}
        />
      </section>

      <AuxiliaryIndicatorsCard
        items={auxiliary}
        selectedKey={selectedKey}
        onSelect={selectAndReveal}
        onOpenHelp={onOpenHelp}
      />
    </>
  )
}
