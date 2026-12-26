import { AsOfDate, badgeVariant, CachedBadge, ChangeValue } from '@/components/dashboard/IndicatorMeta'
import { HelpButton, SELECTED_ROW, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { cn } from '@/lib/utils'
import type { IndicatorHelp, IndicatorSnapshot } from '@/types/macro'

interface GlobalIndicesCardProps {
  title: string
  description: string
  items: IndicatorSnapshot[]
  selectedKey: string
  onSelect: (key: string) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

/** 카드 폭이 좁으면(@lg 미만) 역할·설명 열을 접고 변화·추세를 지표명 아래 한 줄로 옮깁니다. */
const WIDE_ONLY = 'hidden @lg:table-cell'

export function GlobalIndicesCard({
  title,
  description,
  items,
  selectedKey,
  onSelect,
  onOpenHelp,
}: GlobalIndicesCardProps) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">{title}</CardTitle>
        <CardDescription>{description}</CardDescription>
      </CardHeader>
      <CardContent className="@container">
        <table className="w-full border-collapse text-sm">
          <thead>
            <tr className="text-muted-foreground border-b text-left text-xs">
              <th className="px-2 py-2 font-medium">
                지표
                <span className="@lg:hidden"> · 1일 변화 · 추세(1M)</span>
              </th>
              <th className={cn('px-3 py-2 font-medium whitespace-nowrap', WIDE_ONLY)}>역할</th>
              <th className="px-2 py-2 text-right font-medium whitespace-nowrap @lg:px-3">현재값</th>
              <th className={cn('px-3 py-2 text-right font-medium whitespace-nowrap', WIDE_ONLY)}>
                1일 변화
              </th>
              <th
                className={cn('px-2 py-2 text-right font-medium whitespace-nowrap', WIDE_ONLY)}
                title="최근 20거래일(1개월) 평균 대비 추세 (환율·유가는 임계값 우선)"
              >
                추세 (1M)
              </th>
            </tr>
          </thead>
          <tbody>
            {items.map((item) => {
              const trend = <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>
              const cached = <CachedBadge cached={item.cached} fetchedAt={item.updatedAt} />
              return (
                <tr
                  key={item.key}
                  className={cn(
                    'hover:bg-accent/60 relative border-b transition-colors last:border-none',
                    selectedKey === item.key && SELECTED_ROW
                  )}
                >
                  <td className="px-2 py-2.5">
                    <div className="flex items-center gap-1">
                      <SelectableLabel
                        label={item.label}
                        selected={selectedKey === item.key}
                        stretched
                        onSelect={() => onSelect(item.key)}
                      />
                      {item.help && (
                        <HelpButton label={item.label} onClick={() => onOpenHelp(item.help!)} />
                      )}
                    </div>
                    <div className="text-muted-foreground hidden text-xs @lg:block">
                      {item.description}
                    </div>
                    <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs @lg:hidden">
                      {item.demo ? (
                        <span className="text-muted-foreground">미수집</span>
                      ) : (
                        <>
                          <ChangeValue changeLabel={item.changeLabel} />
                          {trend}
                          <AsOfDate date={item.asOfDate} className="text-[11px]" />
                          {cached}
                        </>
                      )}
                    </div>
                  </td>
                  <td
                    className={cn(
                      'text-muted-foreground px-3 py-2.5 text-xs whitespace-nowrap',
                      WIDE_ONLY
                    )}
                  >
                    {item.role}
                  </td>
                  <td className="px-2 py-2.5 text-right font-bold whitespace-nowrap tabular-nums @lg:px-3">
                    {item.demo ? '-' : item.formattedValue}
                  </td>
                  <td
                    className={cn('px-3 py-2.5 text-right text-xs whitespace-nowrap', WIDE_ONLY)}
                  >
                    {item.demo ? (
                      <span className="text-muted-foreground">미수집</span>
                    ) : (
                      <>
                        <ChangeValue changeLabel={item.changeLabel} />
                        <AsOfDate date={item.asOfDate} className="block text-[11px]" />
                        {cached}
                      </>
                    )}
                  </td>
                  <td className={cn('px-2 py-2.5 text-right whitespace-nowrap', WIDE_ONLY)}>
                    {!item.demo && trend}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </CardContent>
    </Card>
  )
}
