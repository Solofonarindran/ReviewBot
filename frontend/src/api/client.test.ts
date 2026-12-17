import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, query } from './client'

afterEach(() => vi.restoreAllMocks())

function mockFetch(status: number, body?: unknown) {
    const fetchMock = vi.fn().mockResolvedValue(new Response(
        body === undefined ? null : JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } },
    ))
    vi.stubGlobal('fetch', fetchMock)
    return fetchMock
}

describe('query', () => {
    it('skips empty values and repeats array keys', () => {
        expect(query({ a: 1, b: undefined, c: '', d: ['x', 'y'], e: false }))
            .toBe('?a=1&d=x&d=y&e=false')
    })

    it('returns an empty string without parameters', () => {
        expect(query({})).toBe('')
    })
})

describe('api', () => {
    it('reads the JSON body', async () => {
        const fetchMock = mockFetch(200, { items: [], page: 0, size: 20, total: 0 })
        const page = await api.listReviews({ verdict: 'BLOCKING', page: 1 })
        expect(page.total).toBe(0)
        expect(fetchMock.mock.calls[0][0]).toBe('/api/reviews?verdict=BLOCKING&page=1')
    })

    it('sends the flag as JSON and omits an empty reason', async () => {
        const fetchMock = mockFetch(201, { flaggedBy: 'nari', flaggedAt: '2026-12-01T00:00:00Z' })
        await api.flag(7, 'nari', '')
        const [path, init] = fetchMock.mock.calls[0]
        expect(path).toBe('/api/findings/7/flag')
        expect(init.method).toBe('PUT')
        expect(JSON.parse(init.body)).toEqual({ flaggedBy: 'nari' })
    })

    it('accepts an empty answer (204)', async () => {
        mockFetch(204)
        await expect(api.unflag(7)).resolves.toBeUndefined()
    })

    it('turns an error answer into an ApiError with the server message', async () => {
        mockFetch(409, { detail: 'Ce dépôt est déjà enregistré' })
        const error = await api.registerRepository({ platform: 'GITHUB', fullName: 'a/b', cloneUrl: 'https://x' })
            .catch((e: unknown) => e)
        expect(error).toBeInstanceOf(ApiError)
        expect((error as ApiError).status).toBe(409)
        expect((error as ApiError).message).toBe('Ce dépôt est déjà enregistré')
    })

    it('reports an unreachable server', async () => {
        vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('fail')))
        const error = await api.listRepositories().catch((e: unknown) => e)
        expect((error as ApiError).status).toBe(0)
    })
})
