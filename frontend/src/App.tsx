import { Suspense, lazy, useCallback, useEffect, useState } from 'react'
import { Moon, RefreshCw, Sun } from 'lucide-react'
import { fetchHistory, fetchOverview, isStaticMode, refreshOverview } from '@/api/macroApi'
import { IndicatorHelpModal } from '@/components/dashboard/IndicatorHelpModal'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { ChunkBoundary, ErrorNotice } from '@/components/ui/error-notice'
import { Skeleton } from '@/components/ui/separator'
import { formatRefreshStatus, refreshNotice, summarizeAsOf } from '@/lib/asOf'
import { ZERO_STEPS } from '@/lib/simulatorSteps'
import { readDark, saveDark } from '@/lib/theme'
import { ROUTE_HREF, useRoute } from '@/lib/useRoute'
import type { Route } from '@/lib/useRoute'
import { cn } from '@/lib/utils'
import { RegimePage } from '@/pages/RegimePage'
import type { HistoryResponse, IndicatorHelp, MarketOverviewResponse } from '@/types/macro'

const SimulatorPage = lazy(() =>
  import('@/pages/SimulatorPage').then((m) => ({ default: m.SimulatorPage }))
)

const LeadingPage = lazy(() =>
  import('@/pages/LeadingPage').then((m) => ({ default: m.LeadingPage }))
)

const SOURCE_BADGE = {
  LIVE: { variant: 'positive', text: '실시간 연동' },
  PARTIAL: { variant: 'warning', text: '부분 실시간 (일부 미수집)' },
  CACHED: { variant: 'warning', text: '캐시 유지 (최근 수집 실패)' },
  DEMO: { variant: 'secondary', text: '미연동' },
} as const

const errorMessage = (e: unknown, fallback: string) => (e instanceof Error ? e.message : fallback)

const PAGES: Record<Route, { label: string; description: string }> = {
  regime: {
    label: '현재 국면',
    description: '최신 지표로 지금의 경제 국면과 섹터·테마 흐름을 확인합니다',
  },
  simulator: {
    label: '시뮬레이터',
    description: '주요 변수를 실전 단위로 움직여 파급 효과를 가정합니다',
  },
  leading: {
    label: '선행 신호',
    description: '대표 기업 주가의 흐름과, 그 신호가 과거에 얼마나 맞았는지 확인합니다',
  },
}

/** 각 기관이 이용 조건으로 요구하는 고지문이라 원문 그대로 둡니다. */
function SourceNotices() {
  return (
    <div lang="en" className="w-full space-y-1 text-[11px] leading-relaxed">
      <p>
        This product uses the FRED® API but is not endorsed or certified by the Federal Reserve Bank of St.
        Louis.{' '}
        <a
          href="https://fred.stlouisfed.org/docs/api/terms_of_use.html"
          target="_blank"
          rel="noreferrer"
          className="underline"
        >
          FRED® API Terms of Use
        </a>
      </p>
      <p>
        The Effective Federal Funds Rate data is subject to the Terms of Use posted at newyorkfed.org. The New
        York Fed is not responsible for publication of the Effective Federal Funds Rate data by FinWords, does
        not sanction or endorse any particular republication, and has no liability for your use.
      </p>
      <p>
        BLS.gov cannot vouch for the data or analyses derived from these data after the data have been retrieved
        from BLS.gov.
      </p>
    </div>
  )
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
  const [historyError, setHistoryError] = useState<string | null>(null)
  /** 값을 올리면 지금 선택된 지표·기간으로 차트를 다시 받습니다. */
  const [historyVersion, setHistoryVersion] = useState(0)

  const [activeHelp, setActiveHelp] = useState<IndicatorHelp | null>(null)
  const [dark, setDark] = useState(readDark)
  const [notice, setNotice] = useState('')

  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark)
  }, [dark])

  useEffect(() => {
    document.title = `${PAGES[route].label} — 거시 지표 인과 콘솔`
  }, [route])

  useEffect(() => {
    if (!notice) return
    const timer = setTimeout(() => setNotice(''), 5000)
    return () => clearTimeout(timer)
  }, [notice])

  const reloadHistory = useCallback(() => setHistoryVersion((v) => v + 1), [])

  const loadOverview = useCallback(async () => {
    setLoading(true)
    try {
      const data = await fetchOverview()
      setOverview(data)
      setError(null)
    } catch (e) {
      setError(errorMessage(e, '백엔드 API에 연결할 수 없습니다.'))
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void loadOverview()
  }, [loadOverview])

  // 선택이 바뀌면 이전 요청을 취소하므로 늦게 온 응답이 최신 차트를 덮어쓰지 않습니다.
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    setHistoryLoading(true)
    setHistoryError(null)
    fetchHistory(selectedKey, range, signal)
      .then((data) => {
        if (signal.aborted) return
        setHistory(data)
        setHistoryLoading(false)
      })
      .catch((e: unknown) => {
        if (signal.aborted) return
        setHistory(null)
        setHistoryError(errorMessage(e, '시계열을 받지 못했습니다.'))
        setHistoryLoading(false)
      })
    return () => controller.abort()
  }, [selectedKey, range, historyVersion])

  const handleRefresh = async () => {
    setRefreshing(true)
    setNotice('')
    try {
      const data = await refreshOverview()
      setOverview(data)
      setError(null)
      setNotice(refreshNotice(data.refresh))
      reloadHistory()
    } catch (e) {
      setError(errorMessage(e, '새로고침에 실패했습니다.'))
    } finally {
      setRefreshing(false)
    }
  }

  const retryAll = () => {
    void loadOverview()
    reloadHistory()
  }

  const toggleDark = () => {
    setDark(!dark)
    saveDark(!dark)
  }

  return (
    <div className="bg-background text-foreground min-h-screen">
      <div className="mx-auto flex max-w-7xl flex-col gap-5 px-4 py-5 sm:px-6 lg:px-8">
        {/* Header */}
        <header className="bg-card flex flex-wrap items-center justify-between gap-4 rounded-xl border px-5 py-3.5 shadow-xs">
          <div className="flex flex-col gap-0.5">
            <div className="flex items-center gap-2">
              <h1 className="text-lg font-extrabold tracking-tight">거시 지표 인과 콘솔</h1>
              {overview && route !== 'leading' && (
                <Badge
                  variant={SOURCE_BADGE[overview.dataSource].variant}
                  title={`최근 시도: 성공 ${overview.refresh.succeeded} · 캐시 유지 ${overview.refresh.cached} · 미수집 ${overview.refresh.missing}`}
                >
                  {SOURCE_BADGE[overview.dataSource].text}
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
                  'focus-visible:ring-ring flex-1 rounded-md px-2 py-1.5 sm:px-4 text-center text-[13px] font-bold whitespace-nowrap transition-colors outline-none focus-visible:ring-2',
                  route === r
                    ? 'bg-slate-900 text-white dark:bg-blue-600'
                    : 'text-muted-foreground hover:text-foreground'
                )}
              >
                {PAGES[r].label}
              </a>
            ))}
          </nav>
          <div className="flex flex-wrap items-center gap-2">
            <span role="status" className="text-muted-foreground text-xs empty:hidden">
              {notice}
            </span>
            {/* 선행 신호는 하루 한 번 따로 계산하고, 정적 배포는 스케줄로 갱신하므로 새로고침 버튼을 숨깁니다. */}
            {route !== 'leading' && !isStaticMode && (
              <Button
                variant="outline"
                size="sm"
                onClick={handleRefresh}
                disabled={refreshing || loading}
              >
                <RefreshCw data-icon="inline-start" className={refreshing ? 'animate-spin' : ''} />
                {refreshing ? '갱신 중...' : '새로고침'}
              </Button>
            )}
            <Button
              variant="outline"
              size="icon"
              onClick={toggleDark}
              aria-label="테마 전환"
            >
              {dark ? <Sun /> : <Moon />}
            </Button>
          </div>
        </header>

        {error && overview && route !== 'leading' && (
          <Alert variant="risk">
            <AlertTitle>새로고침 실패 · 이전 화면 유지</AlertTitle>
            <AlertDescription>
              {error} — Spring 백엔드가 8080 포트에서 실행 중인지 확인해 주세요.
            </AlertDescription>
          </Alert>
        )}

        {route === 'leading' ? (
          <ChunkBoundary>
            <Suspense fallback={<Skeleton className="h-[40rem] w-full rounded-xl" />}>
              <LeadingPage />
            </Suspense>
          </ChunkBoundary>
        ) : !overview && !loading ? (
          <ErrorNotice
            title="지표를 불러오지 못했습니다"
            message={
              isStaticMode
                ? `${error ?? '응답이 비어 있습니다.'} — 잠시 후 다시 시도해 주세요.`
                : `${error ?? '응답이 비어 있습니다.'} — 백엔드가 실행 중인지 확인한 뒤 다시 시도해 주세요.`
            }
            onRetry={retryAll}
            className="bg-card min-h-72 rounded-xl border shadow-xs"
          />
        ) : !overview ? (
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
                historyError={historyError}
                onRetryHistory={reloadHistory}
                range={range}
                onRangeChange={setRange}
                selectedKey={selectedKey}
                onSelectKey={setSelectedKey}
                onOpenHelp={setActiveHelp}
              />
            ) : overview.simulator ? (
              <ChunkBoundary>
                <Suspense fallback={<Skeleton className="h-[40rem] w-full rounded-xl" />}>
                  <SimulatorPage
                    simulator={overview.simulator}
                    asOf={summarizeAsOf(overview)}
                    steps={steps}
                    onStepsChange={setSteps}
                    onOpenHelp={setActiveHelp}
                  />
                </Suspense>
              </ChunkBoundary>
            ) : (
              <Alert>
                <AlertTitle>시뮬레이터 데이터가 없습니다</AlertTitle>
                <AlertDescription>새로고침으로 지표를 다시 받아 주세요.</AlertDescription>
              </Alert>
            )}

            <footer className="text-muted-foreground flex flex-wrap items-center justify-between gap-2 pt-1 text-xs">
              <span>
                데이터 소스: 미국 재무부 · 뉴욕 연은 · 미국 노동통계국(BLS.gov) · FRED API · Yahoo Finance Chart
                JSON · OECD
              </span>
              <span className="tabular-nums">
                {formatRefreshStatus(overview.refresh)} (KST)
              </span>
              <SourceNotices />
            </footer>
          </>
        )}
      </div>

      <IndicatorHelpModal help={activeHelp} onClose={() => setActiveHelp(null)} />
    </div>
  )
}

export default App
