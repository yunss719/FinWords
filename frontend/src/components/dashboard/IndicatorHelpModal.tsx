import { useEffect, useRef } from 'react'
import { ArrowDownRight, ArrowUpRight, BookOpen, GitBranch, TrendingUp, X } from 'lucide-react'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Separator } from '@/components/ui/separator'
import type { IndicatorHelp } from '@/types/macro'

interface IndicatorHelpModalProps {
  help: IndicatorHelp | null
  onClose: () => void
}

/**
 * 네이티브 모달 dialog라 포커스 이동·가두기, Escape 닫기, 닫은 뒤 원래 버튼으로 포커스 복원을 브라우저가 처리합니다.
 * 복원은 close()를 거쳐야 일어나므로 닫을 때 바로 onClose를 부르지 않고 close 이벤트를 기다립니다.
 */
export function IndicatorHelpModal({ help, onClose }: IndicatorHelpModalProps) {
  const ref = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    if (help && !ref.current?.open) ref.current?.showModal()
  }, [help])

  if (!help) return null
  const close = () => ref.current?.close()

  return (
    <dialog
      ref={ref}
      aria-label={help.title}
      onClose={onClose}
      // 카드가 dialog를 가득 채우므로 dialog 자신이 눌린 것은 배경을 누른 것입니다.
      onClick={(e) => e.target === e.currentTarget && close()}
      className="text-foreground z-50 m-auto w-[calc(100%-2rem)] max-w-lg bg-transparent backdrop:bg-black/50 backdrop:backdrop-blur-[1px]"
    >
      <Card className="max-h-[85vh] overflow-y-auto overscroll-contain shadow-lg">
        <CardHeader className="gap-2">
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-center gap-2">
              <BookOpen className="text-muted-foreground size-4 shrink-0" />
              <CardTitle className="text-base">{help.title}</CardTitle>
            </div>
            <Button variant="ghost" size="icon" onClick={close} aria-label="도움말 닫기">
              <X />
            </Button>
          </div>
          <CardDescription className="text-foreground/85 text-sm">{help.summary}</CardDescription>
        </CardHeader>

        <CardContent className="flex flex-col gap-4">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="bg-muted/60 flex flex-col gap-1 rounded-lg border p-3">
              <div className="flex items-center gap-1.5 text-xs font-semibold">
                <ArrowUpRight className="size-3.5 text-muted-foreground" />
                <span>수치가 오를 때 (높을 때)</span>
              </div>
              <p className="text-muted-foreground text-xs leading-relaxed">{help.whenHigh}</p>
            </div>
            <div className="bg-muted/60 flex flex-col gap-1 rounded-lg border p-3">
              <div className="flex items-center gap-1.5 text-xs font-semibold">
                <ArrowDownRight className="size-3.5 text-muted-foreground" />
                <span>수치가 내릴 때 (낮을 때)</span>
              </div>
              <p className="text-muted-foreground text-xs leading-relaxed">{help.whenLow}</p>
            </div>
          </div>

          <Separator />

          <div className="flex flex-col gap-2">
            <div className="flex items-center gap-1.5 text-xs font-semibold">
              <GitBranch className="text-muted-foreground size-3.5" />
              <span>다른 경제지표와의 인과 연결</span>
            </div>
            <div className="flex flex-wrap gap-1.5">
              {help.causalLinks.map((link) => (
                <Badge key={link} variant="secondary" className="text-left whitespace-normal font-normal">
                  {link}
                </Badge>
              ))}
            </div>
          </div>

          <div className="bg-muted/50 flex flex-col gap-1.5 rounded-lg border p-3">
            <div className="flex items-center gap-1.5 text-xs font-semibold">
              <TrendingUp className="text-muted-foreground size-3.5" />
              <span>주식 · 섹터 테마에 미치는 영향</span>
            </div>
            <p className="text-muted-foreground text-xs leading-relaxed">{help.stockImpact}</p>
          </div>
        </CardContent>
      </Card>
    </dialog>
  )
}
