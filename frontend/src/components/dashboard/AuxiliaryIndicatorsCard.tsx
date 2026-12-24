import { HelpCircle } from 'lucide-react'
import { AsOfDate, CachedBadge, ChangeValue, Dot } from '@/components/dashboard/IndicatorMeta'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { cadenceOf } from '@/lib/asOf'
import { cn } from '@/lib/utils'
import type { IndicatorHelp, IndicatorSnapshot, SignalLevel } from '@/types/macro'

function badgeVariant(signal: SignalLevel) {
  switch (signal) {
    case 'POSITIVE':
      return 'positive' as const
    case 'WARNING':
      return 'warning' as const
    case 'RISK':
      return 'risk' as const
    default:
      return 'secondary' as const
  }
}

/** CNN 지수는 현재 점수만 제공되어 추세 차트가 없습니다. */
const hasChart = (item: IndicatorSnapshot) => item.key !== 'CNN_FG'

interface AuxiliaryIndicatorsCardProps {
  items: IndicatorSnapshot[]
  selectedKey: string
  onSelect: (key: string) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

export function AuxiliaryIndicatorsCard({ items, selectedKey, onSelect, onOpenHelp }: AuxiliaryIndicatorsCardProps) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">보조 지표</CardTitle>
        <CardDescription>핵심 지표의 배경을 확인하는 금리 · 심리 · 변동성 · 고용 · 관세 지표</CardDescription>
      </CardHeader>
      <CardContent className="grid grid-cols-1 gap-x-6 gap-y-1 lg:grid-cols-2">
        {items.map((item) => (
          <div
            key={item.key}
            onClick={() => hasChart(item) && onSelect(item.key)}
            className={cn(
              'flex w-full items-center justify-between gap-3 rounded-lg px-2.5 py-2 text-left transition-colors',
              hasChart(item) && 'hover:bg-accent cursor-pointer',
              selectedKey === item.key && 'bg-accent'
            )}
          >
            <div className="flex min-w-0 flex-col gap-0.5">
              <div className="flex items-center gap-1">
                <span className="truncate text-sm font-medium">{item.label}</span>
                {item.help && (
                  <button
                    type="button"
                    aria-label={`${item.label} 도움말`}
                    onClick={(e) => {
                      e.stopPropagation()
                      onOpenHelp(item.help!)
                    }}
                    className="text-muted-foreground hover:text-foreground inline-flex shrink-0 items-center"
                  >
                    <HelpCircle className="size-3.5" />
                  </button>
                )}
              </div>
              <span className="text-muted-foreground truncate text-xs">{item.description}</span>
              {!item.demo && (
                <span className="text-muted-foreground text-[11px] tabular-nums">
                  {item.positionBasis === 'SCORE_0_100'
                    ? `지수 점수 ${item.formattedValue} / 100`
                    : `최근 1년 중 ${item.percentile1Y}백분위`}
                </span>
              )}
            </div>
            <div className="flex shrink-0 items-center gap-2">
              {item.demo ? (
                <div className="text-sm font-bold tabular-nums">-</div>
              ) : (
                <>
                  <div className="text-right">
                    <div className="text-sm font-bold tabular-nums">{item.formattedValue}</div>
                    <div className="flex flex-wrap items-center justify-end gap-1 text-[11px]">
                      <ChangeValue changeLabel={item.changeLabel} indicatorKey={item.key} />
                      {item.asOfDate !== undefined && <Dot />}
                      <AsOfDate date={item.asOfDate} cadence={cadenceOf(item.changeLabel)} />
                      <CachedBadge cached={item.cached} fetchedAt={item.updatedAt} />
                    </div>
                  </div>
                  <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>
                </>
              )}
            </div>
          </div>
        ))}
      </CardContent>
    </Card>
  )
}
