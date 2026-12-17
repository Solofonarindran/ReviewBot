import type {
    ConnectionTest, FalsePositiveStat, Finding, FindingFilters, FlagInfo, Page, RegisteredRepository,
    RegisterRepositoryRequest, Repository, Review, ReviewDetail, ReviewFilters, SystemStatus,
} from './types'

/** Erreur renvoyée par l'API : le statut HTTP et un message lisible. */
export class ApiError extends Error {
    readonly status: number

    constructor(status: number, message: string) {
        super(message)
        this.name = 'ApiError'
        this.status = status
    }
}

/** Fabrique une chaîne de requête en ignorant les valeurs vides ; un tableau répète la clé. */
export function query(params: Record<string, string | number | boolean | undefined | (string | number)[]>): string {
    const search = new URLSearchParams()
    for (const [key, value] of Object.entries(params)) {
        if (value === undefined || value === '') continue
        if (Array.isArray(value)) value.forEach((v) => search.append(key, String(v)))
        else search.set(key, String(value))
    }
    const text = search.toString()
    return text === '' ? '' : `?${text}`
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
    let response: Response
    try {
        response = await fetch(path, {
            ...init,
            headers: { Accept: 'application/json', ...(init?.body ? { 'Content-Type': 'application/json' } : {}) },
        })
    } catch {
        throw new ApiError(0, "Le serveur ReviewBot est injoignable")
    }
    if (!response.ok) {
        let message = `${response.status} ${response.statusText}`
        try {
            const body = await response.json()
            message = body.detail ?? body.message ?? body.error ?? message
        } catch {
            // Pas de corps JSON : on garde le statut.
        }
        throw new ApiError(response.status, message)
    }
    if (response.status === 204) return undefined as T
    return (await response.json()) as T
}

const json = (value: unknown) => JSON.stringify(value)

export const api = {
    listReviews: (f: ReviewFilters) =>
        request<Page<Review>>(`/api/reviews${query({ ...f })}`),
    getReview: (id: number) => request<ReviewDetail>(`/api/reviews/${id}`),
    reviewFindings: (id: number, f: FindingFilters) =>
        request<Finding[]>(`/api/reviews/${id}/findings${query({
            category: f.category, severity: f.severity, source: f.source, flagged: f.flagged,
        })}`),
    listFindings: (f: FindingFilters) =>
        request<Page<Finding>>(`/api/findings${query({ ...f })}`),
    flag: (id: number, flaggedBy: string, reason: string) =>
        request<FlagInfo>(`/api/findings/${id}/flag`, {
            method: 'PUT', body: json({ flaggedBy, reason: reason === '' ? undefined : reason }),
        }),
    unflag: (id: number) => request<void>(`/api/findings/${id}/flag`, { method: 'DELETE' }),
    falsePositives: () => request<FalsePositiveStat[]>('/api/stats/false-positives'),
    listRepositories: () => request<Repository[]>('/api/repositories'),
    registerRepository: (r: RegisterRepositoryRequest) =>
        request<RegisteredRepository>('/api/repositories', { method: 'POST', body: json(r) }),
    setEnabled: (id: number, enabled: boolean) =>
        request<Repository>(`/api/repositories/${id}/enabled`, { method: 'PATCH', body: json({ enabled }) }),
    deleteRepository: (id: number) => request<void>(`/api/repositories/${id}`, { method: 'DELETE' }),
    testRepository: (id: number) =>
        request<ConnectionTest>(`/api/repositories/${id}/test`, { method: 'POST' }),
    systemStatus: () => request<SystemStatus>('/api/system/status'),
}
