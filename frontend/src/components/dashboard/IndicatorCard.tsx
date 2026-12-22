import { HelpCircle } from 'lucide-react'
import { AsOfDate, ChangeValue, Dot } from '@/components/dashboard/IndicatorMeta'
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

interface IndicatorCardProps {
  item: IndicatorSnapshot
  selected?: boolean
  onSelect?: (key: string) => void
  onOpenHelp?: (help: IndicatorHelp) => void
}

export function IndicatorCard({ item, selected, onSelect, onOpenHelp }: IndicatorCardProps) {
  const interactive = Boolean(onSelect && item.key !== 'CNN_FG')

  return (
    <Card
      onClick={() => interactive && onSelect?.(item.key)}
      className={cn(
        'gap-3 border-t-[3px] py-4 transition-all',
        item.signal === 'POSITIVE'
          ? 'border-t-emerald-600'
          : item.signal === 'WARNING'
            ? 'border-t-amber-500'
            : item.signal === 'RISK'
              ? 'border-t-rose-600'
              : 'border-t-primary',
        interactive && 'cursor-pointer hover:border-primary/50',
        selected && 'ring-primary/25 border-primary ring-2'
      )}
    >
      <CardHeader className="gap-1.5 px-4">
        <div className="flex items-center justify-between gap-2">
          <div className="flex min-w-0 items-center gap-1">
            <CardDescription className="text-foreground/75 truncate font-semibold">
              {item.label}
            </CardDescription>
            {item.help && onOpenHelp && (
              <button
                type="button"
                aria-label={`${item.label} 도움말`}
                onClick={(e) => {
                  e.stopPropagation()
                  onOpenHelp(item.help!)
                }}
                className="text-muted-foreground hover:text-primary inline-flex shrink-0 items-center"
              >
                <HelpCircle className="size-3.5" />
              </button>
            )}
          </div>
          <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>
        </div>
        <CardTitle className="text-2xl font-extrabold tracking-tight tabular-nums">
          {item.formattedValue}
        </CardTitle>
      </CardHeader>
      <CardContent className="flex flex-col gap-2 px-4">
        <div className="flex items-center justify-between text-xs">
          <span className="inline-flex items-center gap-1">
            <ChangeValue changeLabel={item.changeLabel} indicatorKey={item.key} />
            {item.asOfDate && <Dot />}
            {item.asOfDate && (
              <AsOfDate date={item.asOfDate} cadence={cadenceOf(item.changeLabel)} />
            )}
          </span>
          <span className="text-muted-foreground">
            {item.source}
            {item.demo ? ' · 샘플' : ''}
          </span>
        </div>
        <div className="flex flex-col gap-1">
          <div className="bg-secondary h-1.5 w-full overflow-hidden rounded-full">
            <div
              className="bg-primary h-full rounded-full transition-all"
              style={{ width: `${Math.max(4, Math.min(100, item.percentile1Y))}%` }}
            />
          </div>
          <div className="text-muted-foreground flex justify-between text-[11px]">
            <span>1년 범위 내 위치</span>
            <span className="tabular-nums">{item.percentile1Y}백분위</span>
          </div>
        </div>
      </CardContent>
    </Card>
  )
}
