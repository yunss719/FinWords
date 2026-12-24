import { HelpCircle } from 'lucide-react'
import { AsOfDate, CachedBadge, ChangeValue, Dot } from '@/components/dashboard/IndicatorMeta'
import { PositionTrack } from '@/components/dashboard/PositionTrack'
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
  className?: string
  item: IndicatorSnapshot
  selected?: boolean
  onSelect?: (key: string) => void
  onOpenHelp?: (help: IndicatorHelp) => void
}

export function IndicatorCard({ className, item, selected, onSelect, onOpenHelp }: IndicatorCardProps) {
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
        selected && 'ring-primary/25 border-primary ring-2',
        className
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
          {!item.demo && <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>}
        </div>
        <CardTitle className="text-2xl font-extrabold tracking-tight tabular-nums">
          {item.demo ? '-' : item.formattedValue}
        </CardTitle>
      </CardHeader>
      {!item.demo && (
        <CardContent className="flex flex-col gap-2 px-4">
          <div className="flex items-center justify-between text-xs">
            <span className="inline-flex items-center gap-1">
              <ChangeValue changeLabel={item.changeLabel} indicatorKey={item.key} />
              {item.asOfDate && <Dot />}
              {item.asOfDate && (
                <AsOfDate date={item.asOfDate} cadence={cadenceOf(item.changeLabel)} />
              )}
            </span>
            <span className="text-muted-foreground">{item.source}</span>
          </div>
          {item.detail && (
            <div className="bg-secondary/60 flex flex-wrap items-center justify-between gap-x-2 rounded-md px-2 py-1 text-xs">
              <span className="text-muted-foreground">{item.detail.label}</span>
              <span className="inline-flex items-center gap-1.5">
                <span className="font-bold tabular-nums">{item.detail.formattedValue}</span>
                <ChangeValue changeLabel={item.detail.changeLabel} indicatorKey={item.detail.key} />
              </span>
            </div>
          )}
          <div className="flex flex-col gap-1">
            {item.positionBasis === 'SCORE_0_100' ? (
              <PositionTrack position={item.value} low="0점" high="100점" label="지수 점수" />
            ) : (
              <PositionTrack position={item.percentile1Y ?? 50} />
            )}
            <CachedBadge cached={item.cached} fetchedAt={item.updatedAt} className="w-fit" />
          </div>
        </CardContent>
      )}
    </Card>
  )
}
