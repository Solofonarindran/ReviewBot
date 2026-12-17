import type { Category, ReviewStatus, Severity, Verdict } from '../api/types'
import { CATEGORY_LABEL, SEVERITY_LABEL, STATUS_LABEL, VERDICT_LABEL } from '../lib/format'

const VERDICT_STYLE: Record<Verdict, string> = {
    PENDING: 'bg-slate-200 text-slate-700',
    APPROVED: 'bg-green-100 text-green-800',
    TO_FIX: 'bg-amber-100 text-amber-800',
    BLOCKING: 'bg-red-100 text-red-800',
}
const SEVERITY_STYLE: Record<Severity, string> = {
    BLOCKING: 'bg-red-100 text-red-800',
    MAJOR: 'bg-orange-100 text-orange-800',
    MINOR: 'bg-yellow-100 text-yellow-800',
    INFO: 'bg-sky-100 text-sky-800',
}

const base = 'inline-block rounded px-2 py-0.5 text-xs font-semibold whitespace-nowrap'

export function VerdictBadge({ verdict }: { verdict: Verdict }) {
    return <span className={`${base} ${VERDICT_STYLE[verdict]}`}>{VERDICT_LABEL[verdict]}</span>
}

export function SeverityBadge({ severity }: { severity: Severity }) {
    return <span className={`${base} ${SEVERITY_STYLE[severity]}`}>{SEVERITY_LABEL[severity]}</span>
}

export function CategoryBadge({ category }: { category: Category }) {
    return <span className={`${base} bg-slate-100 text-slate-700`}>{CATEGORY_LABEL[category]}</span>
}

export function StatusBadge({ status }: { status: ReviewStatus }) {
    const style = status === 'FAILED' ? 'bg-red-100 text-red-800' : 'bg-slate-100 text-slate-700'
    return <span className={`${base} ${style}`}>{STATUS_LABEL[status]}</span>
}
