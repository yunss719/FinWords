import { Component } from 'react'
import type { ReactNode } from 'react'
import { RotateCcw } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'

/** 내용을 표시할 수 없을 때의 안내와 다시 시도 버튼 */
export function ErrorNotice({
  title,
  message,
  onRetry,
  className,
}: {
  title: string
  message: string
  onRetry: () => void
  className?: string
}) {
  return (
    <div
      role="alert"
      className={cn('flex flex-col items-center justify-center gap-2 p-4 text-center', className)}
    >
      <p className="text-sm font-semibold">{title}</p>
      <p className="text-muted-foreground text-xs">{message}</p>
      <Button variant="outline" size="sm" onClick={onRetry} className="mt-1">
        <RotateCcw />
        다시 시도
      </Button>
    </div>
  )
}

/** 나눠 받는 화면 조각을 받지 못했을 때(배포 직후·연결 끊김) 앱 전체가 빈 화면이 되지 않게 합니다. */
export class ChunkBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <ErrorNotice
        title="화면 일부를 불러오지 못했습니다"
        message="새 버전이 배포되었거나 연결이 끊겼을 수 있습니다. 페이지를 다시 불러옵니다."
        // 실패한 동적 import는 브라우저가 기억하므로 페이지를 새로 받아야 합니다.
        onRetry={() => window.location.reload()}
        className="bg-card h-72 rounded-xl border"
      />
    )
  }
}
