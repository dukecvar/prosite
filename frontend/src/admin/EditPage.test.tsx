import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import type { AdminContent } from '../api/client'
import { renderPage, loggedOutSession } from '../pages/testUtils'
import EditPage from './EditPage'

const content: AdminContent = {
  name: 'Duke Cvar',
  titles: ['T1', 'T2'],
  location: 'Fort Collins',
  bioMd: 'Reach me at {{email}}',
  summaryMd: 's',
  email: 'real@example.com',
  phone: '+1 555 0100',
  linkedinUrl: 'https://linkedin.com/in/x',
  githubUrl: 'https://github.com/x',
  projects: [],
  masterResumeMd: 'm',
  briefResumeMd: 'b',
  fullResumeMd: 'f',
}
const fetchMock = vi.fn()
beforeEach(() => {
  fetchMock.mockReset()
  vi.stubGlobal('fetch', fetchMock)
})
afterEach(() => vi.unstubAllGlobals())

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

function renderEdit(field: string, session = loggedOutSession) {
  return renderPage(<EditPage />, `/admin/edit/${field}`, '/admin/edit/:field', session)
}
const saveBody = () => {
  const call = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')
  return JSON.parse(call![1].body)
}

it('saves only the location', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValueOnce(json(200, content)).mockResolvedValueOnce(json(200, { status: 'ok' }))
  renderEdit('location')
  const input = await screen.findByLabelText('Location')
  expect(input).toHaveValue('Fort Collins')
  await user.clear(input)
  await user.type(input, 'Denver')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(saveBody()).toEqual({ location: 'Denver' })
})

it('saves titles as a trimmed array without blank lines', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValueOnce(json(200, content)).mockResolvedValueOnce(json(200, { status: 'ok' }))
  renderEdit('titles')
  const box = await screen.findByLabelText('Titles (one per line)')
  expect(box).toHaveValue('T1\nT2')
  await user.clear(box)
  await user.type(box, ' A {Enter}B{Enter}{Enter}')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(saveBody()).toEqual({ titles: ['A', 'B'] })
})

it('contact shows the real email and saves the four fields', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValueOnce(json(200, content)).mockResolvedValueOnce(json(200, { status: 'ok' }))
  renderEdit('contact')
  expect(await screen.findByLabelText('Email')).toHaveValue('real@example.com')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(saveBody()).toEqual({
    email: 'real@example.com',
    phone: '+1 555 0100',
    linkedinUrl: 'https://linkedin.com/in/x',
    githubUrl: 'https://github.com/x',
  })
  expect(document.title).not.toContain('real@example.com')
})

it('renders the not-found page for an unknown field', async () => {
  renderEdit('nope')
  expect(await screen.findByText('Page not found')).toBeInTheDocument()
  expect(fetchMock).not.toHaveBeenCalled()
})

it('shows the retry state when loading fails and recovers', async () => {
  const user = userEvent.setup()
  fetchMock.mockRejectedValueOnce(new TypeError('network')).mockResolvedValueOnce(json(200, content))
  renderEdit('name')
  expect(await screen.findByRole('button', { name: 'Retry' })).toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'Retry' }))
  expect(await screen.findByLabelText('Name')).toHaveValue('Duke Cvar')
})

it('on a 401 load shows a logged-out message and refreshes the session', async () => {
  const refreshMe = vi.fn().mockResolvedValue(undefined)
  fetchMock.mockResolvedValueOnce(json(401, { error: 'unauthorized', message: 'raw' }))
  renderEdit('name', { ...loggedOutSession, refreshMe })
  expect(await screen.findByRole('alert')).toHaveTextContent(/session has expired/i)
  expect(refreshMe).toHaveBeenCalled()
  expect(screen.queryByRole('button', { name: 'Retry' })).not.toBeInTheDocument()
})

it('renders the projects editor with fetched projects', async () => {
  fetchMock.mockResolvedValueOnce(
    json(200, { ...content, projects: [{ slug: 'p1', name: 'P1', url: null, description: 'd' }] }),
  )
  renderEdit('projects')
  expect(await screen.findByLabelText('Slug')).toHaveValue('p1')
})

it('renders the master resume editor and saves only masterResumeMd', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValueOnce(json(200, content)).mockResolvedValueOnce(json(200, { status: 'ok' }))
  renderEdit('master')
  const box = await screen.findByLabelText(/master resume/i)
  expect(box).toHaveValue('m')
  await user.type(box, '2')
  await user.click(screen.getByRole('button', { name: 'Save' }))
  expect(await screen.findByText('Saved')).toBeInTheDocument()
  expect(saveBody()).toEqual({ masterResumeMd: 'm2' })
})
