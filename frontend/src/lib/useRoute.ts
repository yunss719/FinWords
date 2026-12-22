import { useEffect, useState } from 'react'

export type Route = 'regime' | 'simulator'

/** 해시 라우팅이라 정적 서버에서도 새로고침이 안전합니다. */
export const ROUTE_HREF: Record<Route, string> = {
  regime: '#/',
  simulator: '#/simulator',
}

function readRoute(): Route {
  // /simulator 로 직접 들어온 주소는 해시 주소로 통일합니다.
  if (!window.location.hash && /^\/simulator\/?$/.test(window.location.pathname)) {
    window.history.replaceState(null, '', `/${ROUTE_HREF.simulator}`)
  }
  return /^#\/simulator\/?$/.test(window.location.hash) ? 'simulator' : 'regime'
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
