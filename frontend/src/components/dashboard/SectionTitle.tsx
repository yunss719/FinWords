import { HelpCircle } from 'lucide-react'
import { cn } from '@/lib/utils'

export function SectionTitle({ no, title, sub }: { no?: string; title: string; sub: string }) {
  return (
    <div className="flex flex-wrap items-center gap-x-2">
      {no && (
        <span className="bg-primary text-primary-foreground inline-flex h-5 min-w-6 items-center justify-center rounded px-1 text-[11px] font-bold tabular-nums">
          {no}
        </span>
      )}
      <h3 className="text-sm font-bold">{title}</h3>
      <span className="text-muted-foreground text-xs">{sub}</span>
    </div>
  )
}

export function HelpButton({ label, onClick }: { label: string; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label={`${label} 도움말`}
      // 행 전체를 덮는 SelectableLabel 위에서도 눌리도록 한 층 올립니다.
      className="text-muted-foreground hover:text-primary focus-visible:ring-ring relative z-10 inline-flex shrink-0 items-center rounded-sm outline-none focus-visible:ring-2"
    >
      <HelpCircle className="size-3.5" />
    </button>
  )
}

interface SelectableLabelProps {
  label: string
  onSelect?: () => void
  /** 차트에 표시 중인 지표인지. 선택 상태를 보여 주는 목록에서만 넘깁니다. */
  selected?: boolean
  /** 누르는 영역과 포커스 테두리를 가장 가까운 `relative` 행 전체로 넓힙니다. */
  stretched?: boolean
}

/** 선택된 지표 행의 공통 표시 */
export const SELECTED_ROW = 'bg-accent ring-primary/40 ring-1 ring-inset'

/** onSelect가 있으면 차트를 여는 버튼, 없으면 일반 글자 */
export function SelectableLabel({ label, onSelect, selected, stretched }: SelectableLabelProps) {
  const className = 'truncate text-left text-[13px] font-semibold'
  return onSelect ? (
    <button
      type="button"
      onClick={onSelect}
      aria-pressed={selected}
      className={cn(
        className,
        'cursor-pointer outline-none',
        stretched
          ? 'after:absolute after:inset-0 after:rounded-lg focus-visible:after:ring-2 focus-visible:after:ring-ring focus-visible:after:ring-inset'
          : 'focus-visible:ring-ring rounded-sm hover:underline focus-visible:ring-2'
      )}
    >
      {label}
    </button>
  ) : (
    <span className={className}>{label}</span>
  )
}
