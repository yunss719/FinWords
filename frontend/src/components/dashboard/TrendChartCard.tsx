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
import { Skeleton } from '@/components/ui/separator'
import type { HistoryResponse } from '@/types/macro'

const RANGES = ['1M', '3M', '6M', '1Y'] as const

interface TrendChartCardProps {
  history: HistoryResponse | null
  loading: boolean
  range: string
  onRangeChange: (nextRange: string) => void
}

export function TrendChartCard({ history, loading, range, onRangeChange }: TrendChartCardProps) {
  return (
    <Card>
      <CardHeader className="gap-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <CardTitle className="text-base">{history?.label ?? '지표 시계열 추세'}</CardTitle>
            {history?.demo && <Badge variant="secondary">샘플</Badge>}
          </div>
          <div className="bg-muted inline-flex items-center gap-0.5 rounded-lg p-0.5">
            {RANGES.map((r) => (
              <Button
                key={r}
                variant={range === r ? 'secondary' : 'ghost'}
                size="sm"
                onClick={() => onRangeChange(r)}
                className={range === r ? 'bg-background h-7 px-2.5 shadow-xs' : 'h-7 px-2.5'}
              >
                {r}
              </Button>
            ))}
          </div>
        </div>
        <CardDescription>
          상단 지표 카드나 하단 리스크 행을 클릭하면 해당 지표의 추세를 이 차트에서 바로 확인할 수 있습니다.
        </CardDescription>
      </CardHeader>
      <CardContent>
        {loading || !history ? (
          <Skeleton className="h-64 w-full" />
        ) : history.points.length === 0 ? (
          <p className="text-muted-foreground flex h-64 items-center justify-center text-sm">
            이 지표는 시계열을 제공하지 않습니다.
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
                  domain={['auto', 'auto']}
                  tick={{ fontSize: 11, fill: 'var(--muted-foreground)' }}
                  tickLine={false}
                  axisLine={false}
                />
                <Tooltip
                  contentStyle={{
                    backgroundColor: 'var(--card)',
                    borderColor: 'var(--border)',
                    borderRadius: '0.5rem',
                    fontSize: '12px',
                    color: 'var(--foreground)',
                  }}
                />
                <Area
                  type="monotone"
                  dataKey="value"
                  stroke="var(--chart-1)"
                  strokeWidth={2}
                  fill="url(#macroFill)"
                  dot={false}
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        )}
      </CardContent>
    </Card>
  )
}
