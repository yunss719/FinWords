import { useMemo } from 'react'
import {
  Area,
  AreaChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { ErrorNotice } from '@/components/ui/error-notice'
import { Skeleton } from '@/components/ui/separator'
import type { HistoryResponse } from '@/types/macro'

const RANGES = ['1M', '3M', '6M', '1Y'] as const

interface TrendChartCardProps {
  history: HistoryResponse | null
  loading: boolean
  /** 시계열 요청이 실패했을 때의 안내 문구 */
  error: string | null
  onRetry: () => void
  range: string
  onRangeChange: (nextRange: string) => void
}

interface TooltipPayloadItem {
  value?: number | string
}

function ChartTooltip({
  active,
  payload,
  label,
}: {
  active?: boolean
  payload?: TooltipPayloadItem[]
  label?: string
}) {
  if (!active || !payload?.length) return null
  const raw = payload[0]?.value
  const formatted = typeof raw === 'number' ? raw.toFixed(2) : (raw ?? '-')
  return (
    <div className="bg-card text-foreground border-border rounded-lg border px-3 py-2 shadow-sm">
      <div className="text-xs">{label}</div>
      <div
        className="mt-0.5 font-bold tabular-nums"
        style={{ fontSize: 'calc(12px + 2pt)', color: 'var(--chart-1)' }}
      >
        {formatted}
      </div>
    </div>
  )
}

function computeYAxis(values: number[]): { domain: [number, number]; ticks: number[] } {
  let min = Math.min(...values)
  let max = Math.max(...values)
  if (min === max) {
    const pad = Math.abs(min) * 0.05 || 1
    min -= pad
    max += pad
  }
  const span = max - min
  const rawStep = span / 4
  const mag = Math.pow(10, Math.floor(Math.log10(rawStep)))
  const mults = [1, 2, 2.5, 5, 10]
  let step = mag
  for (const m of mults) {
    const candidate = m * mag
    const lo = Math.floor(min / candidate) * candidate
    const hi = Math.ceil(max / candidate) * candidate
    const count = Math.round((hi - lo) / candidate) + 1
    step = candidate
    if (count <= 6) break
  }
  const lo = Math.floor(min / step) * step
  const hi = Math.ceil(max / step) * step
  const decimals = step < 1 ? Math.max(0, Math.ceil(-Math.log10(step)) + 1) : 0
  const round = (n: number) => Number(n.toFixed(decimals))
  const ticks: number[] = []
  for (let v = lo; v <= hi + step * 1e-6; v += step) {
    ticks.push(round(v))
  }
  return { domain: [ticks[0], ticks[ticks.length - 1]], ticks }
}

function fmtStat(v: number): string {
  return Math.abs(v) >= 100
    ? v.toLocaleString('en-US', { maximumFractionDigits: 2 })
    : v.toFixed(2)
}

export function TrendChartCard({
  history,
  loading,
  error,
  onRetry,
  range,
  onRangeChange,
}: TrendChartCardProps) {
  const { yAxis, stats } = useMemo(() => {
    const pts = history?.points ?? []
    if (!pts.length || history?.demo) return { yAxis: null, stats: null }
    const values = pts.map((p) => p.value)
    const high = Math.max(...values)
    const low = Math.min(...values)
    const latest = values[values.length - 1]
    const fromHighPct = high > 0 ? ((latest - high) / high) * 100 : null
    return {
      yAxis: computeYAxis(values),
      stats: { high, low, fromHighPct },
    }
  }, [history])

  return (
    <Card>
      <CardHeader className="gap-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-2">
            <CardTitle className="text-base">{history?.label ?? '지표 시계열 추세'}</CardTitle>
            {history?.demo && <Badge variant="secondary">미수집</Badge>}
            {stats && (
              <span className="text-muted-foreground flex flex-wrap items-center gap-x-2 text-xs tabular-nums">
                {stats.fromHighPct !== null && (
                  <span className="text-foreground font-semibold">
                    고점 대비 {stats.fromHighPct >= 0 ? '0.0%' : `${stats.fromHighPct.toFixed(1)}%`}
                  </span>
                )}
                <span>최고 {fmtStat(stats.high)}</span>
                <span>최저 {fmtStat(stats.low)}</span>
              </span>
            )}
          </div>
          <div className="bg-muted inline-flex items-center gap-0.5 rounded-lg p-0.5">
            {RANGES.map((r) => (
              <Button
                key={r}
                variant={range === r ? 'secondary' : 'ghost'}
                size="sm"
                aria-pressed={range === r}
                onClick={() => onRangeChange(r)}
                className={range === r ? 'bg-background h-7 px-2.5 shadow-xs' : 'h-7 px-2.5'}
              >
                {r}
              </Button>
            ))}
          </div>
        </div>
        <CardDescription>
          지표를 누르면 이 차트에 추세가 표시됩니다.
        </CardDescription>
      </CardHeader>
      <CardContent>
        {loading ? (
          <Skeleton className="h-64 w-full" />
        ) : error || !history ? (
          <ErrorNotice
            title="차트를 불러오지 못했습니다"
            message={error ?? '시계열 응답이 비어 있습니다.'}
            onRetry={onRetry}
            className="h-64"
          />
        ) : history.demo || history.points.length === 0 ? (
          <p className="text-muted-foreground flex h-64 items-center justify-center text-sm">
            {history.demo
              ? '실데이터를 받지 못해 시계열 차트를 표시할 수 없습니다.'
              : '이 지표는 시계열을 제공하지 않습니다.'}
          </p>
        ) : (
          <div className="h-64 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={history.points} margin={{ top: 8, right: 8, left: -12, bottom: 0 }}>
                <defs>
                  <linearGradient id="macroFill" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="var(--chart-1)" stopOpacity={0.22} />
                    <stop offset="95%" stopColor="var(--chart-1)" stopOpacity={0} />
                  </linearGradient>
                </defs>
                <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="var(--border)" />
                <XAxis
                  dataKey="date"
                  tick={{ fontSize: 11, fill: 'var(--muted-foreground)' }}
                  tickLine={false}
                  axisLine={false}
                  minTickGap={32}
                />
                <YAxis
                  domain={yAxis ? yAxis.domain : ['auto', 'auto']}
                  ticks={yAxis?.ticks}
                  tick={{ fontSize: 11, fill: 'var(--muted-foreground)' }}
                  tickLine={false}
                  axisLine={false}
                />
                <Tooltip content={<ChartTooltip />} />
                <Area
                  type="monotone"
                  dataKey="value"
                  stroke="var(--chart-1)"
                  strokeWidth={2}
                  fill="url(#macroFill)"
                  dot={false}
                  isAnimationActive={false}
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        )}
      </CardContent>
    </Card>
  )
}
