import { Badge } from '@/components/ui/badge'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import type { RegimeAssessment, SignalLevel } from '@/types/macro'

function signalToBadge(tone: SignalLevel) {
  switch (tone) {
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

function signalToAlert(tone: SignalLevel) {
  switch (tone) {
    case 'POSITIVE':
      return 'positive' as const
    case 'WARNING':
      return 'warning' as const
    case 'RISK':
      return 'risk' as const
    default:
      return 'default' as const
  }
}

export function RegimeBanner({ regime }: { regime: RegimeAssessment }) {
  return (
    <Alert variant={signalToAlert(regime.tone)}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <AlertTitle className="text-base">{regime.title}</AlertTitle>
          <Badge variant={signalToBadge(regime.tone)}>리스크 지수 {regime.riskScore}/100</Badge>
        </div>
        <span className="text-muted-foreground text-xs">거시 4국면 자동 판정</span>
      </div>
      <AlertDescription>{regime.summary}</AlertDescription>
      <div className="mt-1 flex flex-wrap gap-1.5">
        {regime.keyDrivers.slice(0, 4).map((driver) => (
          <Badge key={driver} variant="outline" className="bg-background/60 font-normal">
            {driver}
          </Badge>
        ))}
      </div>
    </Alert>
  )
}
