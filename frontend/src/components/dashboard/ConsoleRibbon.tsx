import type { ReactNode } from 'react'

/** 상단 딥 네이비 결론 리본 */
export function ConsoleRibbon({
  eyebrow,
  headline,
  badge,
  summary,
  chips = [],
  meta,
  actions,
}: {
  eyebrow: string
  headline: string
  /** 제목 옆 상태 배지 */
  badge?: ReactNode
  summary?: string
  /** 근거 칩 */
  chips?: string[]
  meta?: ReactNode
  actions?: ReactNode
}) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3 bg-gradient-to-r from-[#0f172a] via-[#172554] to-[#1e3a8a] px-5 py-4 text-slate-50">
      <div className="flex min-w-0 flex-1 basis-80 flex-col gap-1">
        <div className="flex items-center gap-2">
          <span className="size-2.5 shrink-0 rounded-full bg-sky-400 shadow-[0_0_0_3px_rgba(56,189,248,0.25),0_0_10px_#38bdf8]" />
          <span className="text-xs font-semibold text-blue-200">{eyebrow}</span>
        </div>
        <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1">
          <h2 className="text-base font-bold tracking-tight text-white tabular-nums sm:text-lg">
            {headline}
          </h2>
          {badge}
        </div>
        {summary && <p className="text-[13px] text-blue-50 tabular-nums">{summary}</p>}
        {chips.length > 0 && (
          <ul aria-label="핵심 근거" className="my-1 flex flex-wrap gap-1.5">
            {chips.map((chip) => (
              <li
                key={chip}
                className="rounded-md border border-blue-300/30 bg-white/10 px-2 py-0.5 text-xs text-blue-50 tabular-nums"
              >
                {chip}
              </li>
            ))}
          </ul>
        )}
        {meta && <div className="text-xs text-blue-100 tabular-nums">{meta}</div>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}

/** 리본 위에 놓이는 버튼·링크 공용 스타일 */
export const ribbonAction =
  'inline-flex h-9 items-center justify-center gap-1.5 rounded-md border border-blue-300/40 bg-white/10 px-3.5 text-xs font-bold whitespace-nowrap text-white transition-colors outline-none hover:bg-white/20 focus-visible:ring-2 focus-visible:ring-sky-300 disabled:pointer-events-none disabled:opacity-50 [&_svg]:size-3.5'

export const ribbonActionPrimary =
  'border-transparent bg-white text-[#172554] hover:bg-blue-50'
