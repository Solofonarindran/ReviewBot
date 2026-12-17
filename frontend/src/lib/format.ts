import type { Category, Finding, ReviewStatus, Severity, Verdict } from '../api/types'

export const VERDICT_LABEL: Record<Verdict, string> = {
    PENDING: 'En attente', APPROVED: 'Approuvée', TO_FIX: 'À corriger', BLOCKING: 'Bloquante',
}
export const SEVERITY_LABEL: Record<Severity, string> = {
    BLOCKING: 'Bloquant', MAJOR: 'Majeur', MINOR: 'Mineur', INFO: 'Info',
}
export const CATEGORY_LABEL: Record<Category, string> = {
    BUG: 'Bug', STYLE: 'Style', SECURITY: 'Sécurité', COVERAGE: 'Couverture', DOC: 'Doc', CODE: 'Code',
}
export const STATUS_LABEL: Record<ReviewStatus, string> = {
    QUEUED: 'En file', RUNNING: 'En cours', DONE: 'Terminée', FAILED: 'Échec', CANCELLED: 'Annulée',
}

/** Vrai tant que la revue n'est pas terminée : l'écran se rafraîchit seul. */
export function isActive(status: ReviewStatus): boolean {
    return status === 'QUEUED' || status === 'RUNNING'
}

/** Durée entre deux instants ISO, par exemple "3m12" ; "-" si l'un des deux manque. */
export function duration(start?: string, end?: string): string {
    if (!start || !end) return '-'
    const seconds = Math.max(0, Math.round((Date.parse(end) - Date.parse(start)) / 1000))
    const minutes = Math.floor(seconds / 60)
    const rest = String(seconds % 60).padStart(2, '0')
    return `${minutes}m${rest}`
}

export function shortSha(sha: string): string {
    return sha.slice(0, 7)
}

export function formatDate(iso?: string): string {
    if (!iso) return '-'
    return new Date(iso).toLocaleString('fr-FR', { dateStyle: 'short', timeStyle: 'short' })
}

/** Un nombre entre 0 et 1 en pourcentage entier. */
export function percent(rate: number): string {
    return `${Math.round(rate * 100)} %`
}

export function location(f: Finding): string {
    const file = f.filePath ?? '-'
    return f.lineStart === undefined ? file : `${file}:${f.lineStart}`
}

/** Regroupe les problèmes par fichier en gardant l'ordre d'arrivée (les plus graves d'abord). */
export function groupByFile(findings: Finding[]): [string, Finding[]][] {
    const groups = new Map<string, Finding[]>()
    for (const finding of findings) {
        const file = finding.filePath ?? '(sans fichier)'
        groups.set(file, [...(groups.get(file) ?? []), finding])
    }
    return [...groups.entries()]
}

/** Nombre de pages pour un total et une taille de page. */
export function pageCount(total: number, size: number): number {
    return Math.max(1, Math.ceil(total / Math.max(1, size)))
}
