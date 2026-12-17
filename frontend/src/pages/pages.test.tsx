import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Finding, Review } from '../api/types'
import FindingItem from '../components/FindingItem'
import ReviewsPage from './ReviewsPage'
import { webhookUrl } from './RepositoriesPage'

afterEach(() => vi.restoreAllMocks())

const review: Review = {
    id: 5, repositoryId: 1, prNumber: '214', prTitle: 'Ajout paiement', prAuthor: 'a', status: 'DONE',
    verdict: 'BLOCKING', blockingCount: 2, majorCount: 5, minorCount: 9, queuedAt: '2026-12-01T10:00:00Z',
    startedAt: '2026-12-01T10:00:00Z', finishedAt: '2026-12-01T10:03:12Z',
}

function routeFetch(routes: Record<string, unknown>) {
    vi.stubGlobal('fetch', vi.fn(async (path: string) => {
        const key = Object.keys(routes).find((k) => path.startsWith(k))
        return new Response(JSON.stringify(key ? routes[key] : {}), { status: key ? 200 : 404 })
    }))
}

describe('ReviewsPage', () => {
    it('lists the reviews with repository name, counters and duration', async () => {
        routeFetch({
            '/api/repositories': [{ id: 1, platform: 'GITHUB', fullName: 'acme/shop-api', cloneUrl: 'https://x',
                enabled: true, hasApiToken: true, createdAt: '2026-12-01T00:00:00Z', updatedAt: '2026-12-01T00:00:00Z' }],
            '/api/reviews': { items: [review], page: 0, size: 20, total: 1 },
        })
        render(<MemoryRouter><ReviewsPage /></MemoryRouter>)

        expect(await screen.findByText('#214 Ajout paiement')).toBeInTheDocument()
        const table = within(screen.getByRole('table'))
        expect(await table.findByText('acme/shop-api')).toBeInTheDocument()
        expect(table.getByText('Bloquante')).toBeInTheDocument()
        expect(table.getByText('3m12')).toBeInTheDocument()
    })

    it('shows the error when the server answers badly', async () => {
        vi.stubGlobal('fetch', vi.fn(async () => new Response('{"detail":"panne"}', { status: 500 })))
        render(<MemoryRouter><ReviewsPage /></MemoryRouter>)

        expect(await screen.findAllByRole('alert')).not.toHaveLength(0)
    })
})

describe('FindingItem', () => {
    const finding: Finding = {
        id: 9, source: 'PMD', category: 'BUG', severity: 'MAJOR', title: 'NPE possible', lineStart: 72, inDiff: true,
    }

    it('flags a finding with the user name and the reason', async () => {
        const fetchMock = vi.fn(async () => new Response('{}', { status: 201 }))
        vi.stubGlobal('fetch', fetchMock)
        const onChange = vi.fn()
        render(<FindingItem finding={finding} onChange={onChange} />)

        fireEvent.click(screen.getByText(/Flag/))
        fireEvent.change(screen.getByLabelText('Votre nom'), { target: { value: 'nari' } })
        fireEvent.change(screen.getByLabelText('Motif'), { target: { value: 'absurde' } })
        fireEvent.click(screen.getByText('Valider'))

        await waitFor(() => expect(onChange).toHaveBeenCalled())
        const [path, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit]
        expect(path).toBe('/api/findings/9/flag')
        expect(JSON.parse(init.body as string)).toEqual({ flaggedBy: 'nari', reason: 'absurde' })
    })

    it('greys a flagged finding and lets the user remove the flag', async () => {
        const fetchMock = vi.fn(async () => new Response(null, { status: 204 }))
        vi.stubGlobal('fetch', fetchMock)
        const onChange = vi.fn()
        const flagged: Finding = { ...finding, flag: { flaggedBy: 'nari', reason: 'faux', flaggedAt: '2026-12-01T00:00:00Z' } }
        render(<FindingItem finding={flagged} onChange={onChange} />)

        expect(screen.getByText(/Signalé par nari/)).toBeInTheDocument()
        fireEvent.click(screen.getByText('Retirer le flag'))

        await waitFor(() => expect(onChange).toHaveBeenCalled())
        expect((fetchMock.mock.calls[0] as unknown as [string, RequestInit])[1].method).toBe('DELETE')
    })
})

describe('webhookUrl', () => {
    it('points to the endpoint of the platform', () => {
        expect(webhookUrl('GITHUB', 'http://localhost:8080')).toBe('http://localhost:8080/api/webhooks/github')
        expect(webhookUrl('GITLAB', 'https://r.example')).toBe('https://r.example/api/webhooks/gitlab')
    })
})
