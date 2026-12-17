import { Link } from 'react-router-dom'
import { api } from '../api/client'
import FindingFilterBar, { readFindingFilters } from '../components/FindingFilterBar'
import FindingItem from '../components/FindingItem'
import { Card, ErrorBox, Loading, Pagination, Select } from '../components/Ui'
import { percent } from '../lib/format'
import { useLoad, useUrlState } from '../lib/hooks'

const SIZE = 30

export default function FindingsPage() {
    const url = useUrlState()
    const repositories = useLoad(() => api.listRepositories(), [])
    const filters = { ...readFindingFilters(url), repositoryId: url.getNumber('repositoryId'), size: SIZE }
    const findings = useLoad(() => api.listFindings(filters), [JSON.stringify(filters)])
    const stats = useLoad(() => api.falsePositives(), [findings.data?.total])

    return (
        <>
            <h1 className="text-xl font-semibold">Explorateur de findings</h1>
            <div className="flex flex-wrap items-end gap-4">
                <Select
                    label="Dépôt"
                    value={url.get('repositoryId')}
                    onChange={(v) => url.set('repositoryId', v)}
                    options={(repositories.data ?? []).map((r) => ({ value: String(r.id), label: r.fullName }))}
                />
            </div>
            <FindingFilterBar url={url} />
            <ErrorBox message={findings.error} />
            <Loading loading={findings.loading && !findings.data} />
            {findings.data && (
                <Card>
                    <ul>
                        {findings.data.items.map((f) => (
                            <div key={f.id}>
                                <FindingItem finding={f} onChange={findings.reload} showLocation />
                                {f.reviewId !== undefined && (
                                    <Link className="text-xs text-indigo-700 hover:underline" to={`/reviews/${f.reviewId}`}>
                                        Voir la review #{f.reviewId}
                                    </Link>
                                )}
                            </div>
                        ))}
                        {findings.data.items.length === 0 && <p className="py-4 text-sm text-slate-500">Aucun problème.</p>}
                    </ul>
                    <Pagination page={findings.data.page} size={findings.data.size} total={findings.data.total}
                                onPage={(p) => url.set('page', String(p))} />
                </Card>
            )}
            {stats.data && stats.data.length > 0 && (
                <Card title="Faux positifs par outil">
                    <p className="flex flex-wrap gap-x-6 text-sm">
                        {stats.data.map((s) => (
                            <span key={s.source}>{s.source} <strong>{percent(s.rate)}</strong> ({s.flagged}/{s.findings})</span>
                        ))}
                    </p>
                </Card>
            )}
        </>
    )
}
