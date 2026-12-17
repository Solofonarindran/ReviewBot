import { Link, useParams } from 'react-router-dom'
import { api } from '../api/client'
import { SEVERITIES } from '../api/types'
import { StatusBadge, VerdictBadge } from '../components/Badges'
import FindingFilterBar, { readFindingFilters } from '../components/FindingFilterBar'
import FindingItem from '../components/FindingItem'
import { Card, ErrorBox, Loading } from '../components/Ui'
import { duration, formatDate, groupByFile, isActive, SEVERITY_LABEL, shortSha } from '../lib/format'
import { useLoad, useUrlState } from '../lib/hooks'

export default function ReviewDetailPage() {
    const id = Number(useParams().id)
    const url = useUrlState()
    const filters = readFindingFilters(url)
    const detail = useLoad(() => api.getReview(id), [id], 3000)
    const active = detail.data ? isActive(detail.data.review.status) : false
    const findings = useLoad(() => api.reviewFindings(id, filters), [id, JSON.stringify(filters)], active ? 3000 : undefined)

    if (detail.error) return <ErrorBox message={detail.error} />
    if (!detail.data) return <Loading loading />
    const { review, runs } = detail.data

    return (
        <>
            <Link className="text-sm text-indigo-700 hover:underline" to="/">← Retour</Link>
            <Card>
                <div className="flex flex-wrap items-center gap-3">
                    <h1 className="text-xl font-semibold">PR #{review.prNumber} « {review.prTitle} »</h1>
                    {review.status === 'DONE' ? <VerdictBadge verdict={review.verdict} /> : <StatusBadge status={review.status} />}
                </div>
                <p className="mt-1 text-sm text-slate-600">
                    par {review.prAuthor} · commit {shortSha(detail.data.headCommitSha)} ·{' '}
                    {detail.data.sourceBranch} → {detail.data.targetBranch} · {formatDate(review.queuedAt)} ·{' '}
                    durée {duration(review.startedAt, review.finishedAt)}
                </p>
                {review.coverageChangedLines !== undefined && (
                    <p className="mt-1 text-sm">Couverture des lignes modifiées : {review.coverageChangedLines} %</p>
                )}
                {detail.data.errorMessage && <ErrorBox message={detail.data.errorMessage} />}
                <p className="mt-2 flex gap-4 text-sm">
                    {SEVERITIES.map((s) => (
                        <span key={s}>{SEVERITY_LABEL[s]} : <strong>{detail.data?.findingsBySeverity[s] ?? 0}</strong></span>
                    ))}
                </p>
                {runs.length > 0 && (
                    <ul className="mt-3 flex flex-wrap gap-2 text-xs">
                        {runs.map((r) => (
                            <li key={r.id} className="rounded border border-slate-200 px-2 py-1" title={r.errorMessage}>
                                {r.tool} : {r.status} ({r.findingsCount})
                            </li>
                        ))}
                    </ul>
                )}
            </Card>
            <FindingFilterBar url={url} />
            <ErrorBox message={findings.error} />
            <Loading loading={findings.loading && !findings.data} />
            {findings.data && (
                <Card>
                    {findings.data.length === 0 && <p className="text-sm text-slate-500">Aucun problème pour ces filtres.</p>}
                    {groupByFile(findings.data).map(([file, items]) => (
                        <div key={file} className="mb-4">
                            <h3 className="font-mono text-sm font-semibold">
                                {file} <span className="font-sans text-xs font-normal text-slate-500">({items.length} problème{items.length > 1 ? 's' : ''})</span>
                            </h3>
                            <ul>
                                {items.map((f) => <FindingItem key={f.id} finding={f} onChange={findings.reload} />)}
                            </ul>
                        </div>
                    ))}
                </Card>
            )}
        </>
    )
}
