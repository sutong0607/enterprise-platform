function toRgb(hex: string): [number, number, number] {
  const normalized = hex.replace('#', '')
  return [
    parseInt(normalized.slice(0, 2), 16),
    parseInt(normalized.slice(2, 4), 16),
    parseInt(normalized.slice(4, 6), 16),
  ]
}

function mix(from: string, to: string, weight: number): string {
  const a = toRgb(from)
  const b = toRgb(to)
  const channel = (index: number) =>
    Math.round(a[index] + (b[index] - a[index]) * weight)
      .toString(16)
      .padStart(2, '0')
  return `#${channel(0)}${channel(1)}${channel(2)}`
}

/** Apply dark mode and Element Plus primary colour derivatives to <html>. */
export function applyTheme(dark: boolean, primaryColor: string): void {
  if (typeof document === 'undefined') return
  const root = document.documentElement
  root.classList.toggle('dark', dark)
  root.style.colorScheme = dark ? 'dark' : 'light'
  root.style.setProperty('--el-color-primary', primaryColor)
  // Element Plus derives its light/dark tints by mixing with the surface colour.
  const surface = dark ? '#111827' : '#ffffff'
  for (const level of [3, 5, 7, 8, 9]) {
    root.style.setProperty(
      `--el-color-primary-light-${level}`,
      mix(primaryColor, surface, level / 10),
    )
  }
  root.style.setProperty(
    '--el-color-primary-dark-2',
    mix(primaryColor, dark ? '#ffffff' : '#000000', 0.2),
  )
}
