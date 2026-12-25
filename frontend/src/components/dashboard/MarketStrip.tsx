import {
  AsOfDate,
  badgeVariant,
  CachedBadge,
  ChangeValue,
  DirectionalChange,
} from '@/components/dashboard/IndicatorMeta'
import { Badge } from '@/components/ui/badge'
import { cn } from '@/lib/utils'
import type { IndicatorSnapshot } from '@/types/macro'

const pct = (v: number) => `${v > 0 ? '+' : ''}${v.toFixed(1)}%`

function Metric({ label, value }: { label: string; value?: number | null }) {
  return (
    <span className="inline-flex items-baseline gap-1 whitespace-nowrap">
      <span className="text-muted-foreground">{label}</span>
      {value == null ? '-' : <DirectionalChange change={pct(value)} />}
    </span>
  )
}

interface MarketStripProps {
  items: IndicatorSnapshot[]
  selectedKey: string
  onSelect: (key: string) => void
}

/** 주가지수·환율·VIX의 현재값과 1일·5거래일 변화, 1년 고점 대비 */
export function MarketStrip({ items, selectedKey, onSelect }: MarketStripProps) {
  return (
    <section aria-label="시장 스냅샷" className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-6">
      {items.map((item) => (
        <button
          key={item.key}
          type="button"
          aria-pressed={selectedKey === item.key}
          onClick={() => onSelect(item.key)}
          className={cn(
            'bg-card hover:border-primary/50 focus-visible:ring-ring flex min-w-0 flex-col gap-0.5 rounded-xl border px-3 py-2.5 text-left text-[11px] shadow-xs transition-colors outline-none focus-visible:ring-2',
            selectedKey === item.key && 'border-primary ring-primary/25 ring-2'
          )}
        >
          <span className="flex h-5 w-full items-center justify-between gap-1">
            <span className="truncate text-xs font-semibold">{item.label}</span>
            {/* 단순 추세(회색)는 생략하고 기준이 있는 상태만 배지로 보여 줍니다. */}
            {!item.demo && item.signal !== 'NEUTRAL' && (
              <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>
            )}
          </span>
          <span className="text-lg leading-tight font-extrabold tracking-tight tabular-nums">
            {item.demo ? '-' : item.formattedValue}
          </span>
          {item.demo ? (
            <span className="text-muted-foreground">미수집</span>
          ) : (
            <>
              <span className="flex flex-wrap items-baseline gap-x-1.5 text-xs">
                <ChangeValue changeLabel={item.changeLabel} />
                <AsOfDate date={item.asOfDate} className="text-[11px]" />
              </span>
              <Metric label="5D" value={item.change5DPct} />
              <Metric label="고점 대비" value={item.fromHigh1YPct} />
              <CachedBadge cached={item.cached} fetchedAt={item.updatedAt} className="w-fit" />
            </>
          )}
        </button>
      ))}
    </section>
  )
}
