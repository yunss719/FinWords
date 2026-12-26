import {
  AsOfDate,
  badgeVariant,
  CachedBadge,
  ChangeValue,
  Dot,
} from '@/components/dashboard/IndicatorMeta'
import { HelpButton, SELECTED_ROW, SelectableLabel } from '@/components/dashboard/SectionTitle'
import { Badge } from '@/components/ui/badge'
import { cadenceOf } from '@/lib/asOf'
import { fmtSigned } from '@/lib/macroEngine'
import { cn } from '@/lib/utils'
import type { IndicatorHelp, IndicatorSnapshot } from '@/types/macro'

const GROUPS: { title: string; keys: string[] }[] = [
  { title: '금리', keys: ['DGS2', 'DGS10', 'DFII10', 'T10Y2Y'] },
  { title: '물가 · 에너지', keys: ['PCEPILFE', 'CPIAUCSL', 'BZ=F'] },
  { title: '성장 · 고용', keys: ['OECD_CLI_G20', 'UNRATE', 'ICSA'] },
  { title: '신용 · 달러 · 변동성', keys: ['BAMLH0A0HYM2', 'NFCI', 'DX-Y.NYB', '^MOVE'] },
]

export const GROUPED_KEYS = new Set(GROUPS.flatMap((g) => g.keys))

function IndicatorRow({
  item,
  selected,
  onSelect,
  onOpenHelp,
}: {
  item: IndicatorSnapshot
  selected: boolean
  onSelect: (key: string) => void
  onOpenHelp: (help: IndicatorHelp) => void
}) {
  return (
    <li
      title={item.description}
      onClick={() => onSelect(item.key)}
      className={cn(
        'hover:bg-accent/60 flex cursor-pointer flex-col gap-0.5 rounded-lg px-2 py-1.5 transition-colors',
        selected && SELECTED_ROW
      )}
    >
      <div className="flex items-center justify-between gap-2">
        <div
          className="flex min-w-0 items-center gap-1"
          // 이름·도움말 버튼은 스스로 동작하므로 행 클릭과 겹치지 않게 합니다.
          onClick={(e) => e.stopPropagation()}
        >
          <SelectableLabel
            label={item.label}
            selected={selected}
            onSelect={() => onSelect(item.key)}
          />
          {item.help && <HelpButton label={item.label} onClick={() => onOpenHelp(item.help!)} />}
        </div>
        {!item.demo && <Badge variant={badgeVariant(item.signal)}>{item.signalText}</Badge>}
      </div>
      {item.demo ? (
        <span className="text-muted-foreground text-xs">미수집</span>
      ) : (
        <>
          <div className="flex flex-wrap items-baseline justify-between gap-x-2">
            <span className="text-lg leading-tight font-extrabold tracking-tight tabular-nums">
              {item.formattedValue}
            </span>
            <span className="flex flex-wrap items-baseline gap-x-1 text-[11px]">
              <ChangeValue changeLabel={item.changeLabel} />
              <Dot />
              <AsOfDate date={item.asOfDate} cadence={cadenceOf(item.changeLabel)} />
            </span>
          </div>
          {item.detail && (
            <div className="text-muted-foreground flex flex-wrap items-baseline gap-x-1.5 text-[11px]">
              {item.detail.label}
              <span className="text-foreground font-semibold tabular-nums">
                {item.detail.formattedValue}
              </span>
              {/* 기준금리는 변화량보다 2년물과의 차이가 중요합니다. */}
              {item.detail.key === 'DFEDTARU' ? (
                <span className="text-foreground tabular-nums">
                  (차이 {fmtSigned((item.value - parseFloat(item.detail.formattedValue)) * 100)}bp)
                </span>
              ) : (
                <ChangeValue changeLabel={item.detail.changeLabel} />
              )}
            </div>
          )}
          <CachedBadge cached={item.cached} fetchedAt={item.updatedAt} className="w-fit" />
        </>
      )}
    </li>
  )
}

interface IndicatorGroupsProps {
  items: IndicatorSnapshot[]
  selectedKey: string
  onSelect: (key: string) => void
  onOpenHelp: (help: IndicatorHelp) => void
}

/** 핵심 지표를 금리 · 물가 · 성장 · 신용 네 묶음으로 보여 줍니다. */
export function IndicatorGroups({ items, selectedKey, onSelect, onOpenHelp }: IndicatorGroupsProps) {
  const byKey = new Map(items.map((i) => [i.key, i]))
  return (
    <section aria-label="핵심 지표" className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
      {GROUPS.map((group) => (
        <div key={group.title} className="bg-card flex min-w-0 flex-col gap-1 rounded-xl border p-3 shadow-xs">
          <h3 className="text-muted-foreground px-2 text-xs font-bold">{group.title}</h3>
          <ul className="flex flex-col gap-0.5">
            {group.keys.map((key) => {
              const item = byKey.get(key)
              return (
                item && (
                  <IndicatorRow
                    key={key}
                    item={item}
                    selected={selectedKey === key}
                    onSelect={onSelect}
                    onOpenHelp={onOpenHelp}
                  />
                )
              )
            })}
          </ul>
        </div>
      ))}
    </section>
  )
}
