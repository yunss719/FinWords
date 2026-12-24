import { useCallback, useEffect, useState } from 'react'
import { Moon, RefreshCw, Sun } from 'lucide-react'
import { fetchHistory, fetchOverview, refreshOverview } from '@/api/macroApi'
import { IndicatorHelpModal } from '@/components/dashboard/IndicatorHelpModal'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/separator'
import { summarizeAsOf } from '@/lib/asOf'
import { ZERO_STEPS } from '@/lib/simulatorSteps'
import { ROUTE_HREF, useRoute } from '@/lib/useRoute'
import type { Route } from '@/lib/useRoute'
import { cn } from '@/lib/utils'
import { RegimePage } from '@/pages/RegimePage'
import { SimulatorPage } from '@/pages/SimulatorPage'
import type { HistoryResponse, IndicatorHelp, MarketOverviewResponse } from '@/types/macro'

const PAGES: Record<Route, { label: string; description: string }> = {
  regime: {
    label: '현재 국면',
    description: '최신 지표로 지금의 경제 국면과 섹터·테마 흐름을 확인합니다',
  },
  simulator: {
    label: '시뮬레이터',
    description: '주요 변수를 실전 단위로 움직여 파급 효과를 가정합니다',
  },
}

export function App() {
  const route = useRoute()
  // 페이지를 오가도 가정이 유지되도록 App에서 보관합니다.
  const [steps, setSteps] = useState(ZERO_STEPS)
  const [overview, setOverview] = useState<MarketOverviewResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const [selectedKey, setSelectedKey] = useState('DFII10')
  const [range, setRange] = useState('1Y')
  const [history, setHistory] = useState<HistoryResponse | null>(null)
  const [historyLoading, setHistoryLoading] = useState(true)

  const [activeHelp, setActiveHelp] = useState<IndicatorHelp | null>(null)
  const [dark, setDark] = useState(false)

  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark)
  }, [dark])

  useEffect(() => {
    document.title = `${PAGES[route].label} — 거시 지표 인과 콘솔`
  }, [route])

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
                      ? '부분 실시간 (일부 미수집)'
                      : '미연동'}
                </Badge>
              )}
            </div>
            <p className="text-muted-foreground text-xs">
              {PAGES[route].description}
            </p>
          </div>
          <nav
            aria-label="페이지"
            className="bg-secondary order-last flex w-full items-center gap-0.5 rounded-lg border p-0.5 md:order-none md:ml-auto md:w-auto"
          >
            {(Object.keys(PAGES) as Route[]).map((r) => (
              <a
                key={r}
                href={ROUTE_HREF[r]}
                aria-current={route === r ? 'page' : undefined}
                className={cn(
                  'focus-visible:ring-ring flex-1 rounded-md px-4 py-1.5 text-center text-[13px] font-bold whitespace-nowrap transition-colors outline-none focus-visible:ring-2',
                  route === r
                    ? 'bg-slate-900 text-white dark:bg-blue-600'
                    : 'text-muted-foreground hover:text-foreground'
                )}
              >
                {PAGES[r].label}
              </a>
            ))}
          </nav>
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
            {route === 'regime' ? (
              <RegimePage
                overview={overview}
                history={history}
                historyLoading={historyLoading}
                range={range}
                onRangeChange={setRange}
                selectedKey={selectedKey}
                onSelectKey={setSelectedKey}
                onOpenHelp={setActiveHelp}
              />
            ) : overview.simulator ? (
              <SimulatorPage
                simulator={overview.simulator}
                asOf={summarizeAsOf(overview)}
                steps={steps}
                onStepsChange={setSteps}
                onOpenHelp={setActiveHelp}
              />
            ) : (
              <Alert>
                <AlertTitle>시뮬레이터 데이터가 없습니다</AlertTitle>
                <AlertDescription>새로고침으로 지표를 다시 받아 주세요.</AlertDescription>
              </Alert>
            )}

            <footer className="text-muted-foreground flex flex-wrap items-center justify-between gap-2 pt-1 text-xs">
              <span>데이터 소스: FRED API · Yahoo Finance Chart JSON · OECD · CNN Fear &amp; Greed</span>
              <span className="tabular-nums">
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
