import { render } from '@testing-library/react'
import { vi } from 'vitest'
import { useSession } from './SessionContext'

function Probe() {
  useSession()
  return null
}

describe('useSession', () => {
  it('throws a clear error outside a provider', () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    expect(() => render(<Probe />)).toThrow(/SessionContext\.Provider/)
    vi.restoreAllMocks()
  })
})
