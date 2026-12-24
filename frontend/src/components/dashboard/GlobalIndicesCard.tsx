import { HelpCircle } from 'lucide-react'
import { AsOfDate, CachedBadge, ChangeValue } from '@/components/dashboard/IndicatorMeta'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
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

interface GlobalIndicesCardProps {
  title: string
  description: string
  items: IndicatorSnapshot[]
  onSelect?: (key: string) => void
  onOpenHelp?: (help: IndicatorHelp) => void
}

export function GlobalIndicesCard({
  title,
  description,
  items,
  onSelect,
  onOpenHelp,
}: GlobalIndicesCardProps) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">{title}</CardTitle>
        <CardDescription>{description}</CardDescription>
      </CardHeader>
      <CardContent>
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-sm">
            <thead>
              <tr className="text-muted-foreground border-b text-left text-xs">
                <th className="py-2 pr-3 font-medium">지표</th>
                <th className="py-2 px-3 font-medium whitespace-nowrap">역할</th>
                <th className="py-2 px-3 text-right font-medium whitespace-nowrap">현재값</th>
                <th className="py-2 px-3 text-right font-medium whitespace-nowrap">1일 변화</th>
                <th
                  className="py-2 pl-3 text-right font-medium whitespace-nowrap"
                  title="최근 20거래일(1개월) 평균 대비 추세 (환율·유가는 임계값 우선)"
                >
                  추세 (1M)
                </th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr
                  key={item.key}
                  onClick={() => onSelect?.(item.key)}
                  className="hover:bg-accent/60 cursor-pointer border-b last:border-none transition-colors"
                >
                  <td className="py-2.5 pr-3">
                    <div className="flex items-center gap-1 font-medium">
                      <span>{item.label}</span>
                      {item.help && onOpenHelp && (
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
                    <div className="text-muted-foreground text-xs">{item.description}</div>
                  </td>
                  <td className="text-muted-foreground py-2.5 px-3 text-xs whitespace-nowrap">
                    {item.role}
                  </td>
                  <td className="py-2.5 px-3 text-right font-bold whitespace-nowrap tabular-nums">
                    {item.demo ? '-' : item.formattedValue}
                  </td>
                  <td className="py-2.5 px-3 text-right text-xs whitespace-nowrap">
                    {!item.demo && (
                      <>
                        <ChangeValue changeLabel={item.changeLabel} indicatorKey={item.key} />
                        <AsOfDate date={item.asOfDate} className="block text-[11px]" />
                        <CachedBadge cached={item.cached} fetchedAt={item.updatedAt} className="mt-0.5" />
                      </>
                    )}
                  </td>
                  <td className="py-2.5 pl-3 text-right">
                    {!item.demo && (
                      <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </CardContent>
    </Card>
  )
}
