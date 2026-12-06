
import css from './tokens.css?raw'

// jsdom does not evaluate media queries, so assert on the stylesheet text:
// a light-OS user with no stored choice must get light tokens before React mounts.
describe('tokens.css first-paint theme', () => {

  it('has a prefers-color-scheme: light block for :root without data-theme', () => {
    const m = css.match(
      /@media \(prefers-color-scheme: light\)\s*\{\s*:root:not\(\[data-theme\]\)\s*\{([^}]*)\}/,
    )
    expect(m).not.toBeNull()
    const block = m![1]
    const light = css.match(/:root\[data-theme='light'\]\s*\{([^}]*)\}/)![1]
    for (const prop of ['--bg', '--panel', '--text', '--accent', '--muted', '--border']) {
      const re = new RegExp(`${prop}:\\s*([^;]+);`)
      expect(block.match(re)?.[1]).toBe(light.match(re)?.[1])
    }
    expect(block).toContain('color-scheme: light')
  })
})
