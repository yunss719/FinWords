import { HelpCircle } from 'lucide-react'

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
      className="text-muted-foreground hover:text-primary inline-flex shrink-0 items-center"
    >
      <HelpCircle className="size-3.5" />
    </button>
  )
}

/** onSelect가 있으면 차트를 여는 버튼, 없으면 일반 글자 */
export function SelectableLabel({ label, onSelect }: { label: string; onSelect?: () => void }) {
  const className = 'truncate text-left text-[13px] font-semibold'
  return onSelect ? (
    <button type="button" onClick={onSelect} className={`${className} hover:underline`}>
      {label}
    </button>
  ) : (
    <span className={className}>{label}</span>
  )
}
