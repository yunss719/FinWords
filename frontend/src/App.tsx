import { useCallback, useEffect, useState } from 'react'
import { Moon, RefreshCw, Sun } from 'lucide-react'
import { fetchHistory, fetchOverview, refreshOverview } from '@/api/macroApi'
import { GlobalIndicesCard } from '@/components/dashboard/GlobalIndicesCard'
import { IndicatorCard } from '@/components/dashboard/IndicatorCard'
import { IndicatorHelpModal } from '@/components/dashboard/IndicatorHelpModal'
import { MacroSimulatorSection } from '@/components/dashboard/MacroSimulatorSection'
import { RegimeBanner } from '@/components/dashboard/RegimeBanner'
import { RiskSignalsCard } from '@/components/dashboard/RiskSignalsCard'
import { TrendChartCard } from '@/components/dashboard/TrendChartCard'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/separator'
import type { HistoryResponse, IndicatorHelp, MarketOverviewResponse } from '@/types/macro'

export function App() {
  const [overview, setOverview] = useState<MarketOverviewResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const [selectedKey, setSelectedKey] = useState('DGS10')
  const [range, setRange] = useState('1Y')
  const [history, setHistory] = useState<HistoryResponse | null>(null)
  const [historyLoading, setHistoryLoading] = useState(true)

  const [activeHelp, setActiveHelp] = useState<IndicatorHelp | null>(null)
  const [dark, setDark] = useState(false)

  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark)
  }, [dark])

  const loadOverview = useCallback(async () => {
    try {
      setError(null)
      const data = await fetchOverview()
      setOverview(data)
    } catch (e) {
      setError(e instanceof Error ? e.message : '백엔드 API에 연결할 수 없습니다.')
    } finally {
      setLoading(false)
    }
  }, [])

  const loadHistory = useCallback(async (key: string, r: string) => {
    setHistoryLoading(true)
    try {
      const data = await fetchHistory(key, r)
      setHistory(data)
    } catch {
      setHistory(null)
    } finally {
      setHistoryLoading(false)
    }
  }, [])

  useEffect(() => {
    void loadOverview()
  }, [loadOverview])

  useEffect(() => {
    void loadHistory(selectedKey, range)
  }, [selectedKey, range, loadHistory])

  const handleRefresh = async () => {
    setRefreshing(true)
    try {
      const data = await refreshOverview()
      setOverview(data)
      await loadHistory(selectedKey, range)
    } catch (e) {
      setError(e instanceof Error ? e.message : '새로고침에 실패했습니다.')
    } finally {
      setRefreshing(false)
    }
  }

  return (
    <div className="bg-background text-foreground min-h-screen">
      <div className="mx-auto flex max-w-7xl flex-col gap-5 px-4 py-5 sm:px-6 lg:px-8">
        {/* Header */}
        <header className="bg-card flex flex-wrap items-center justify-between gap-4 rounded-xl border px-5 py-3.5 shadow-xs">
          <div className="flex flex-col gap-0.5">
            <div className="flex items-center gap-2">
              <h1 className="text-lg font-extrabold tracking-tight">거시 지표 인과 콘솔</h1>
              {overview && (
                <Badge
                  variant={
                    overview.dataSource === 'LIVE'
                      ? 'positive'
                      : overview.dataSource === 'PARTIAL'
                        ? 'warning'
                        : 'secondary'
                  }
                >
                  {overview.dataSource === 'LIVE'
                    ? '실시간 연동'
                    : overview.dataSource === 'PARTIAL'
                      ? '부분 실시간 (일부 샘플)'
                      : '데모 모드'}
                </Badge>
              )}
            </div>
            <p className="text-muted-foreground text-xs">
              원인 막대를 조절해 연쇄 거시 반응과 GICS·핵심 테마 파급 추이를 한눈에 확인합니다
            </p>
          </div>
          <div className="flex items-center gap-2">
            <Button variant="outline" size="sm" onClick={handleRefresh} disabled={refreshing}>
              <RefreshCw data-icon="inline-start" className={refreshing ? 'animate-spin' : ''} />
              {refreshing ? '갱신 중...' : '새로고침'}
            </Button>
            <Button
              variant="outline"
              size="icon"
              onClick={() => setDark((prev) => !prev)}
              aria-label="테마 전환"
            >
              {dark ? <Sun /> : <Moon />}
            </Button>
          </div>
        </header>

        {error && (
          <Alert variant="risk">
            <AlertTitle>백엔드 연결 확인 필요</AlertTitle>
            <AlertDescription>
              {error} — Spring 백엔드가 8080 포트에서 실행 중인지 확인해 주세요.
            </AlertDescription>
          </Alert>
        )}

        {loading || !overview ? (
          <div className="flex flex-col gap-4">
            <Skeleton className="h-72 w-full" />
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <Skeleton className="h-32 w-full" />
              <Skeleton className="h-32 w-full" />
              <Skeleton className="h-32 w-full" />
              <Skeleton className="h-32 w-full" />
            </div>
          </div>
        ) : (
          <>
            {/* Hero: H × I Coupled Macro Console */}
            {overview.simulator && (
              <MacroSimulatorSection
                simulator={overview.simulator}
                onOpenHelp={setActiveHelp}
                onSelectChartKey={(k) => setSelectedKey(k)}
              />
            )}

            {/* Core KPI Cards */}
            <section className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
              {overview.coreIndicators.map((item) => (
                <IndicatorCard
                  key={item.key}
                  item={item}
                  selected={selectedKey === item.key}
                  onSelect={(k) => setSelectedKey(k)}
                  onOpenHelp={setActiveHelp}
                />
              ))}
            </section>

            <RegimeBanner regime={overview.regime} />

            {/* Main Trend Chart + Risk Signals */}
            <section className="grid grid-cols-1 gap-4 lg:grid-cols-12">
              <div className="lg:col-span-7">
                <TrendChartCard
                  history={history}
                  loading={historyLoading}
                  range={range}
                  onRangeChange={setRange}
                />
              </div>
              <div className="lg:col-span-5">
                <RiskSignalsCard
                  items={overview.riskSignals}
                  selectedKey={selectedKey}
                  onSelect={(k) => setSelectedKey(k)}
                  onOpenHelp={setActiveHelp}
                />
              </div>
            </section>

            {/* Global Indices & FX/Commodities */}
            <section className="grid grid-cols-1 gap-4 lg:grid-cols-2">
              <GlobalIndicesCard
                title="주요 글로벌 지수"
                description="미국 · 한국 · 반도체 대표 지수 추세"
                items={overview.globalIndices}
                onSelect={(k) => setSelectedKey(k)}
                onOpenHelp={setActiveHelp}
              />
              <GlobalIndicesCard
                title="환율 · 원자재 · 시장 폭"
                description="자금 흐름(Risk-On / Off) 및 관세 민감 프록시"
                items={overview.macroFxCommodities}
                onSelect={(k) => setSelectedKey(k)}
                onOpenHelp={setActiveHelp}
              />
            </section>

            <footer className="text-muted-foreground flex flex-wrap items-center justify-between gap-2 pt-1 text-[11px]">
              <span>데이터 소스: FRED API · Yahoo Finance Chart JSON · CNN Fear &amp; Greed</span>
              <span className="font-mono tabular-nums">
                마지막 갱신 (KST):{' '}
                {new Date(overview.generatedAt).toLocaleString('ko-KR', { timeZone: 'Asia/Seoul' })}
              </span>
            </footer>
          </>
        )}
      </div>

      <IndicatorHelpModal help={activeHelp} onClose={() => setActiveHelp(null)} />
    </div>
  )
}

export default App
