import { useEffect, useState } from 'react'

export type Route = 'regime' | 'simulator' | 'leading'

/** 해시 라우팅이라 정적 서버에서도 새로고침이 안전합니다. */
export const ROUTE_HREF: Record<Route, string> = {
  regime: '#/',
  simulator: '#/simulator',
  leading: '#/leading',
}

/** 해시 주소에 맞는 화면. 모르는 주소는 첫 화면입니다. */
export function routeOf(hash: string): Route {
  const name = hash.match(/^#\/(simulator|leading)\/?$/)?.[1]
  return (name as Route | undefined) ?? 'regime'
}

function readRoute(): Route {
  // /simulator 로 직접 들어온 주소는 해시 주소로 통일합니다.
  if (!window.location.hash && /^\/simulator\/?$/.test(window.location.pathname)) {
    window.history.replaceState(null, '', `/${ROUTE_HREF.simulator}`)
  }
  return routeOf(window.location.hash)
}

export function useRoute(): Route {
  const [route, setRoute] = useState<Route>(readRoute)

  useEffect(() => {
    const onChange = () => {
      setRoute(readRoute())
      window.scrollTo(0, 0)
    }
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])

  return route
}
