import { useEffect } from 'react'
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

export function IndicatorHelpModal({ help, onClose }: IndicatorHelpModalProps) {
  useEffect(() => {
    if (!help) return
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [help, onClose])

  if (!help) return null

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={help.title}
      className="fixed inset-0 flex items-center justify-center bg-black/50 p-4 backdrop-blur-[1px]"
      onClick={onClose}
    >
      <Card
        className="max-h-[85vh] w-full max-w-lg overflow-y-auto shadow-lg"
        onClick={(e) => e.stopPropagation()}
      >
        <CardHeader className="gap-2">
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-center gap-2">
              <BookOpen className="text-muted-foreground size-4 shrink-0" />
              <CardTitle className="text-base">{help.title}</CardTitle>
            </div>
            <Button variant="ghost" size="icon" onClick={onClose} aria-label="도움말 닫기">
              <X />
            </Button>
          </div>
          <CardDescription className="text-foreground/85 text-sm">{help.summary}</CardDescription>
        </CardHeader>

        <CardContent className="flex flex-col gap-4">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="bg-muted/60 flex flex-col gap-1 rounded-lg border p-3">
              <div className="flex items-center gap-1.5 text-xs font-semibold">
                <ArrowUpRight className="size-3.5 text-rose-600 dark:text-rose-400" />
                <span>수치가 오를 때 (높을 때)</span>
              </div>
              <p className="text-muted-foreground text-xs leading-relaxed">{help.whenHigh}</p>
            </div>
            <div className="bg-muted/60 flex flex-col gap-1 rounded-lg border p-3">
              <div className="flex items-center gap-1.5 text-xs font-semibold">
                <ArrowDownRight className="size-3.5 text-emerald-600 dark:text-emerald-400" />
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
    </div>
  )
}
