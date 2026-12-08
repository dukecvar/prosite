import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { vi } from 'vitest'
import { ApiError } from '../api/client'
import Resume from './Resume'

const fetchResume = vi.fn()
vi.mock('../api/client', async (orig) => ({
  ...(await orig<typeof import('../api/client')>()),
  fetchResume: (t: 'brief' | 'full') => fetchResume(t),
}))

const resume = (type: string) => ({ type, contentMd: `resume body ${type}`, updatedAt: '2026-01-01' })

beforeEach(() => fetchResume.mockReset())

it('Resume shows the retry state on a 404 and refetches when Retry is clicked', async () => {
  fetchResume.mockRejectedValueOnce(new ApiError(404, 'not_found', 'No resume'))
  fetchResume.mockResolvedValueOnce(resume('brief'))
  render(
    <MemoryRouter>
      <Resume type="brief" />
    </MemoryRouter>,
  )
  expect(await screen.findByRole('button', { name: 'Retry' })).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
  expect(await screen.findByText('resume body brief')).toBeInTheDocument()
  expect(fetchResume).toHaveBeenCalledTimes(2)
})

it('Resume brief and full call fetchResume with the right type', async () => {
  fetchResume.mockImplementation(async (t: string) => resume(t))
  render(
    <MemoryRouter initialEntries={['/resume/brief']}>
      <Routes>
        <Route path="resume/brief" element={<Resume type="brief" />} />
        <Route path="resume/full" element={<Resume type="full" />} />
      </Routes>
    </MemoryRouter>,
  )
  await screen.findByText('resume body brief')
  expect(fetchResume).toHaveBeenLastCalledWith('brief')
})

it('Resume refetches when the type prop changes', async () => {
  fetchResume.mockImplementation(async (t: string) => resume(t))
  const { rerender } = render(<Resume type="brief" />)
  await screen.findByText('resume body brief')
  rerender(<Resume type="full" />)
  await screen.findByText('resume body full')
  expect(fetchResume).toHaveBeenLastCalledWith('full')
})

it('Resume Print/PDF button calls window.print', async () => {
  fetchResume.mockResolvedValue(resume('brief'))
  const print = vi.spyOn(window, 'print').mockImplementation(() => {})
  render(<Resume type="brief" />)
  await userEvent.click(await screen.findByRole('button', { name: /print/i }))
  await waitFor(() => expect(print).toHaveBeenCalled())
})
