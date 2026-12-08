import css from './print.css?raw'

// Text-level guard, not a rendering test: jsdom does not evaluate @media print.
function printBlock(): string {
  const start = css.indexOf('@media print')
  expect(start).toBeGreaterThan(-1)
  const open = css.indexOf('{', start)
  let depth = 0
  for (let i = open; i < css.length; i++) {
    if (css[i] === '{') depth++
    else if (css[i] === '}' && --depth === 0) return css.slice(open + 1, i)
  }
  throw new Error('unterminated @media print')
}

describe('layout.css @media print', () => {
  it('forces light, readable colors regardless of theme and still hides chrome', () => {
    const p = printBlock()
    expect(p).toMatch(/--bg:\s*#fff/)
    expect(p).toMatch(/--panel:\s*#fff/)
    expect(p).toMatch(/--text:\s*#000/)
    expect(p).toMatch(/--accent:\s*#000/)
    expect(p).toContain('color-scheme: light')
    // token override must be more specific than :root[data-theme='dark']
    expect(p).toMatch(/html:root\[data-theme\]/)
    expect(p).toMatch(/html:root:not\(\[data-theme\]\)/)
    for (const sel of ['.side-panel', '.topbar', '.scrim', '.print-button']) expect(p).toContain(sel)
    expect(p).toMatch(/display:\s*none/)
  })
})
