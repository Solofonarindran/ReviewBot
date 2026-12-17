import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../api/client'
import type { Platform, Verdict } from '../api/types'
import { PLATFORMS, VERDICTS } from '../api/types'
import { StatusBadge, VerdictBadge } from '../components/Badges'
import { Card, ErrorBox, Loading, Pagination, Select } from '../components/Ui'
import { duration, formatDate, isActive, VERDICT_LABEL } from '../lib/format'
import { useLoad, useUrlState } from '../lib/hooks'

const SIZE = 20

export default function ReviewsPage() {
    const url = useUrlState()
    const navigate = useNavigate()
    const repositories = useLoad(() => api.listRepositories(), [])
    const [search, setSearch] = useState(url.get('q'))

    // La recherche par titre part 400 ms après la dernière frappe.
    useEffect(() => {
        const timer = window.setTimeout(() => { if (search !== url.get('q')) url.set('q', search) }, 400)
        return () => window.clearTimeout(timer)
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [search])

    const filters = {
        repositoryId: url.getNumber('repositoryId'),
        platform: (url.get('platform') || undefined) as Platform | undefined,
        verdict: (url.get('verdict') || undefined) as Verdict | undefined,
        days: url.getNumber('days'),
        q: url.get('q') || undefined,
        page: url.getNumber('page') ?? 0,
        size: SIZE,
    }
    const reviews = useLoad(() => api.listReviews(filters), [JSON.stringify(filters)], 5000)
    const names = new Map((repositories.data ?? []).map((r) => [r.id, r.fullName]))

    return (
        <>
            <h1 className="text-xl font-semibold">Historique des reviews</h1>
            <div className="flex flex-wrap items-end gap-4 rounded-lg border border-slate-200 bg-white p-4">
                <Select
                    label="Dépôt"
                    value={url.get('repositoryId')}
                    onChange={(v) => url.set('repositoryId', v)}
                    options={(repositories.data ?? []).map((r) => ({ value: String(r.id), label: r.fullName }))}
                />
                <Select
                    label="Plateforme"
                    value={url.get('platform')}
                    onChange={(v) => url.set('platform', v)}
                    options={PLATFORMS.map((p) => ({ value: p, label: p }))}
                />
                <Select
                    label="Verdict"
                    value={url.get('verdict')}
                    onChange={(v) => url.set('verdict', v)}
                    options={VERDICTS.map((v) => ({ value: v, label: VERDICT_LABEL[v] }))}
                />
                <Select
                    label="Période"
                    value={url.get('days')}
                    onChange={(v) => url.set('days', v)}
                    allLabel="Toute"
                    options={[{ value: '7', label: '7 jours' }, { value: '30', label: '30 jours' }, { value: '90', label: '90 jours' }]}
                />
                <label className="flex flex-col text-xs font-medium text-slate-600">
                    Titre de la PR
                    <input
                        className="mt-1 rounded border border-slate-300 px-2 py-1 text-sm"
                        placeholder="Rechercher…"
                        value={search}
                        onChange={(e) => setSearch(e.target.value)}
                    />
                </label>
            </div>
            <ErrorBox message={reviews.error} />
            <Loading loading={reviews.loading && !reviews.data} />
            {reviews.data && (
                <Card>
                    <table className="w-full text-left text-sm">
                        <thead className="text-xs text-slate-500">
                        <tr>
                            <th className="py-1">Verdict</th><th>PR</th><th>Dépôt</th>
                            <th title="Bloquants">Bloq</th><th title="Majeurs">Maj</th><th title="Mineurs">Min</th><th>Durée</th><th>Date</th>
                        </tr>
                        </thead>
                        <tbody>
                        {reviews.data.items.map((r) => (
                            <tr
                                key={r.id}
                                className="cursor-pointer border-t border-slate-100 hover:bg-slate-50"
                                onClick={() => navigate(`/reviews/${r.id}`)}
                            >
                                <td className="py-2">
                                    {isActive(r.status) || r.status === 'FAILED' || r.status === 'CANCELLED'
                                        ? <StatusBadge status={r.status} />
                                        : <VerdictBadge verdict={r.verdict} />}
                                </td>
                                <td>
                                    <Link className="text-indigo-700 hover:underline" to={`/reviews/${r.id}`}>
                                        #{r.prNumber} {r.prTitle}
                                    </Link>
                                </td>
                                <td>{names.get(r.repositoryId) ?? `#${r.repositoryId}`}</td>
                                <td>{r.blockingCount}</td><td>{r.majorCount}</td><td>{r.minorCount}</td>
                                <td>{duration(r.startedAt, r.finishedAt)}</td>
                                <td>{formatDate(r.queuedAt)}</td>
                            </tr>
                        ))}
                        {reviews.data.items.length === 0 && (
                            <tr><td colSpan={8} className="py-6 text-center text-slate-500">Aucune review.</td></tr>
                        )}
                        </tbody>
                    </table>
                    <Pagination page={reviews.data.page} size={reviews.data.size} total={reviews.data.total}
                                onPage={(p) => url.set('page', String(p))} />
                </Card>
            )}
        </>
    )
}
