const STORAGE_KEY = 'finwords-theme'

/** 저장된 선택을 우선하고, 없거나 저장소를 쓸 수 없으면 시스템 설정을 따릅니다. */
export function readDark(): boolean {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved === 'dark' || saved === 'light') return saved === 'dark'
  } catch {
    // 저장소가 막힌 브라우저 (사생활 보호 모드 등)
  }
  return window.matchMedia('(prefers-color-scheme: dark)').matches
}

export function saveDark(dark: boolean) {
  try {
    localStorage.setItem(STORAGE_KEY, dark ? 'dark' : 'light')
  } catch {
    // 저장하지 못해도 이번 화면에는 적용됩니다.
  }
}
