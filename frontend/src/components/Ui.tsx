import type { ReactNode } from 'react'
import { pageCount } from '../lib/format'

export function ErrorBox({ message }: { message?: string }) {
    if (!message) return null
    return <p role="alert" className="rounded border border-red-300 bg-red-50 p-3 text-sm text-red-800">{message}</p>
}

export function Loading({ loading }: { loading: boolean }) {
    return loading ? <p className="text-sm text-slate-500">Chargement…</p> : null
}

export function Card({ title, children }: { title?: string; children: ReactNode }) {
    return (
        <section className="rounded-lg border border-slate-200 bg-white p-4 shadow-sm">
            {title && <h2 className="mb-2 text-sm font-semibold text-slate-600">{title}</h2>}
            {children}
        </section>
    )
}

interface SelectProps {
    label: string
    value: string
    onChange: (value: string) => void
    options: { value: string; label: string }[]
    allLabel?: string
}

export function Select({ label, value, onChange, options, allLabel = 'Tous' }: SelectProps) {
    return (
        <label className="flex flex-col text-xs font-medium text-slate-600">
            {label}
            <select
                className="mt-1 rounded border border-slate-300 bg-white px-2 py-1 text-sm text-slate-900"
                value={value}
                onChange={(e) => onChange(e.target.value)}
            >
                <option value="">{allLabel}</option>
                {options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
        </label>
    )
}

/** Choix multiple par cases à cocher : les filtres de catégorie, de gravité et de source se cumulent. */
export function CheckGroup({ label, values, onChange, options }: {
    label: string
    values: string[]
    onChange: (values: string[]) => void
    options: { value: string; label: string }[]
}) {
    const toggle = (value: string) =>
        onChange(values.includes(value) ? values.filter((v) => v !== value) : [...values, value])
    return (
        <fieldset className="text-xs font-medium text-slate-600">
            <legend>{label}</legend>
            <div className="mt-1 flex flex-wrap gap-x-3 gap-y-1">
                {options.map((o) => (
                    <label key={o.value} className="flex items-center gap-1 text-sm font-normal text-slate-800">
                        <input type="checkbox" checked={values.includes(o.value)} onChange={() => toggle(o.value)} />
                        {o.label}
                    </label>
                ))}
            </div>
        </fieldset>
    )
}

export function Pagination({ page, size, total, onPage }: {
    page: number; size: number; total: number; onPage: (page: number) => void
}) {
    const pages = pageCount(total, size)
    if (pages <= 1) return null
    return (
        <nav className="flex items-center justify-center gap-3 py-3 text-sm" aria-label="Pagination">
            <button className="rounded border px-2 py-1 disabled:opacity-40" disabled={page <= 0} onClick={() => onPage(page - 1)}>
                Précédent
            </button>
            <span>Page {page + 1} / {pages}</span>
            <button className="rounded border px-2 py-1 disabled:opacity-40" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>
                Suivant
            </button>
        </nav>
    )
}
