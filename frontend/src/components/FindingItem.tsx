import { useState } from 'react'
import { api } from '../api/client'
import type { Finding } from '../api/types'
import { location } from '../lib/format'
import { CategoryBadge, SeverityBadge } from './Badges'

const USER_KEY = 'reviewbot.user'

function rememberedUser(): string {
    try {
        return window.localStorage.getItem(USER_KEY) ?? ''
    } catch {
        return ''
    }
}

function remember(user: string) {
    try {
        window.localStorage.setItem(USER_KEY, user)
    } catch {
        // Le stockage du navigateur peut être indisponible : le nom n'est alors pas mémorisé.
    }
}

/** Un problème : badges, emplacement, explication, et le flag « faux positif ». Grisé quand il est flaggé. */
export default function FindingItem({ finding, onChange, showLocation = false }: {
    finding: Finding
    onChange: () => void
    showLocation?: boolean
}) {
    const [editing, setEditing] = useState(false)
    const [user, setUser] = useState(rememberedUser)
    const [reason, setReason] = useState('')
    const [error, setError] = useState<string>()

    const submit = async () => {
        try {
            await api.flag(finding.id, user.trim(), reason.trim())
            remember(user.trim())
            setEditing(false)
            setReason('')
            setError(undefined)
            onChange()
        } catch (e) {
            setError(e instanceof Error ? e.message : String(e))
        }
    }

    const remove = async () => {
        try {
            await api.unflag(finding.id)
            onChange()
        } catch (e) {
            setError(e instanceof Error ? e.message : String(e))
        }
    }

    return (
        <li className={`border-t border-slate-100 py-3 ${finding.flag ? 'opacity-50' : ''}`}>
            <div className="flex flex-wrap items-center gap-2">
                <SeverityBadge severity={finding.severity} />
                <CategoryBadge category={finding.category} />
                <span className="font-medium">{finding.title}</span>
                <span className="ml-auto text-xs text-slate-500">
          {showLocation ? `${location(finding)} · ` : finding.lineStart !== undefined ? `l.${finding.lineStart} · ` : ''}
                    {finding.source}
                    {finding.ruleId ? ` · ${finding.ruleId}` : ''}
        </span>
            </div>
            {finding.message && finding.message !== finding.title && (
                <p className="mt-1 text-sm text-slate-700">{finding.message}</p>
            )}
            {finding.suggestion && (
                <p className="mt-1 text-sm text-slate-600">Suggestion : {finding.suggestion}</p>
            )}
            {!finding.inDiff && <p className="mt-1 text-xs text-slate-500">Hors des lignes modifiées par la PR.</p>}
            <div className="mt-1 text-xs">
                {finding.flag ? (
                    <span>
            Signalé par {finding.flag.flaggedBy}
                        {finding.flag.reason ? ` : « ${finding.flag.reason} »` : ''}{' '}
                        <button className="text-indigo-700 underline" onClick={remove}>Retirer le flag</button>
          </span>
                ) : editing ? (
                    <span className="flex flex-wrap items-center gap-2">
            <input
                aria-label="Votre nom"
                className="rounded border px-2 py-1"
                placeholder="Votre nom"
                value={user}
                onChange={(e) => setUser(e.target.value)}
            />
            <input
                aria-label="Motif"
                className="rounded border px-2 py-1"
                placeholder="Motif (optionnel)"
                value={reason}
                maxLength={1000}
                onChange={(e) => setReason(e.target.value)}
            />
            <button className="rounded bg-indigo-600 px-2 py-1 text-white disabled:opacity-40" disabled={user.trim() === ''} onClick={submit}>
              Valider
            </button>
            <button className="underline" onClick={() => setEditing(false)}>Annuler</button>
          </span>
                ) : (
                    <button className="text-indigo-700 underline" onClick={() => setEditing(true)}>
                        Flag « n'importe quoi »
                    </button>
                )}
                {error && <span role="alert" className="ml-2 text-red-700">{error}</span>}
            </div>
        </li>
    )
}
