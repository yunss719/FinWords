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

interface RiskSignalsCardProps {
  items: IndicatorSnapshot[]
  selectedKey: string
  onSelect: (key: string) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

export function RiskSignalsCard({ items, selectedKey, onSelect, onOpenHelp }: RiskSignalsCardProps) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">리스크 · 관세 · 신용 경보등</CardTitle>
        <CardDescription>단순 조정인지, 실제 신용·관세 위기인지 판별하는 지표</CardDescription>
      </CardHeader>
      <CardContent className="flex flex-col gap-1">
        {items.map((item) => (
          <div
            key={item.key}
            onClick={() => onSelect(item.key)}
            className={cn(
              'hover:bg-accent flex w-full cursor-pointer items-center justify-between gap-3 rounded-lg px-2.5 py-2 text-left transition-colors',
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
            </div>
            <div className="flex shrink-0 items-center gap-2">
              <div className="text-right">
                <div className="text-sm font-bold tabular-nums">{item.formattedValue}</div>
                <div className="flex items-center justify-end gap-1 text-[11px]">
                  <ChangeValue changeLabel={item.changeLabel} indicatorKey={item.key} />
                  {item.asOfDate !== undefined && <Dot />}
                  <AsOfDate date={item.asOfDate} cadence={cadenceOf(item.changeLabel)} />
                </div>
              </div>
              <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>
            </div>
          </div>
        ))}
      </CardContent>
    </Card>
  )
}
