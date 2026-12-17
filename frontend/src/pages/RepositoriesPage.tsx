import { useState } from 'react'
import { api } from '../api/client'
import type { Platform, RegisteredRepository } from '../api/types'
import { PLATFORMS } from '../api/types'
import { Card, ErrorBox, Loading } from '../components/Ui'
import { formatDate } from '../lib/format'
import { useLoad } from '../lib/hooks'

const WEBHOOK_PATH: Record<Platform, string> = {
    GITHUB: '/api/webhooks/github',
    GITLAB: '/api/webhooks/gitlab',
    BITBUCKET: '/api/webhooks/bitbucket',
}

export function webhookUrl(platform: Platform, origin: string): string {
    return `${origin}${WEBHOOK_PATH[platform]}`
}

const EMPTY = { platform: 'GITHUB' as Platform, fullName: '', cloneUrl: '', apiToken: '', webhookSecret: '' }

export default function RepositoriesPage() {
    const repositories = useLoad(() => api.listRepositories(), [])
    const [form, setForm] = useState(EMPTY)
    const [created, setCreated] = useState<RegisteredRepository>()
    const [error, setError] = useState<string>()
    const [messages, setMessages] = useState<Record<number, string>>({})

    const attempt = async (action: () => Promise<void>) => {
        try {
            await action()
            setError(undefined)
        } catch (e) {
            setError(e instanceof Error ? e.message : String(e))
        }
    }

    const submit = (e: React.FormEvent) => {
        e.preventDefault()
        void attempt(async () => {
            setCreated(await api.registerRepository({
                platform: form.platform,
                fullName: form.fullName.trim(),
                cloneUrl: form.cloneUrl.trim(),
                apiToken: form.apiToken === '' ? undefined : form.apiToken,
                webhookSecret: form.webhookSecret === '' ? undefined : form.webhookSecret,
            }))
            setForm(EMPTY)
            repositories.reload()
        })
    }

    const test = (id: number) => attempt(async () => {
        const result = await api.testRepository(id)
        setMessages((m) => ({ ...m, [id]: `${result.ok ? '[OK]' : '[KO]'} ${result.message}` }))
    })

    const field = (key: keyof typeof EMPTY, label: string, type = 'text', required = false) => (
        <label className="flex flex-col text-xs font-medium text-slate-600">
            {label}
            <input
                className="mt-1 rounded border border-slate-300 px-2 py-1 text-sm text-slate-900"
                type={type}
                required={required}
                autoComplete="off"
                value={form[key]}
                onChange={(e) => setForm({ ...form, [key]: e.target.value })}
            />
        </label>
    )

    return (
        <>
            <h1 className="text-xl font-semibold">Dépôts</h1>
            <ErrorBox message={error ?? repositories.error} />
            <Loading loading={repositories.loading && !repositories.data} />
            {repositories.data && (
                <Card>
                    <table className="w-full text-left text-sm">
                        <thead className="text-xs text-slate-500">
                        <tr><th className="py-1">Dépôt</th><th>Plateforme</th><th>Statut</th><th>Jeton</th><th>Créé</th><th /></tr>
                        </thead>
                        <tbody>
                        {repositories.data.map((r) => (
                            <tr key={r.id} className="border-t border-slate-100 align-top">
                                <td className="py-2 font-medium">{r.fullName}</td>
                                <td>{r.platform}</td>
                                <td>{r.enabled ? 'actif' : 'inactif'}</td>
                                <td>{r.hasApiToken ? 'oui' : 'non'}</td>
                                <td>{formatDate(r.createdAt)}</td>
                                <td className="space-x-3 text-right text-xs">
                                    <button className="text-indigo-700 underline" onClick={() => test(r.id)}>Tester la connexion</button>
                                    <button
                                        className="text-indigo-700 underline"
                                        onClick={() => void attempt(async () => { await api.setEnabled(r.id, !r.enabled); repositories.reload() })}
                                    >
                                        {r.enabled ? 'Désactiver' : 'Activer'}
                                    </button>
                                    <button
                                        className="text-red-700 underline"
                                        onClick={() => {
                                            if (window.confirm(`Supprimer ${r.fullName} et tout son historique ?`)) {
                                                void attempt(async () => { await api.deleteRepository(r.id); repositories.reload() })
                                            }
                                        }}
                                    >
                                        Supprimer
                                    </button>
                                    {messages[r.id] && <div className="pt-1 text-slate-600">{messages[r.id]}</div>}
                                </td>
                            </tr>
                        ))}
                        {repositories.data.length === 0 && (
                            <tr><td colSpan={6} className="py-6 text-center text-slate-500">Aucun dépôt enregistré.</td></tr>
                        )}
                        </tbody>
                    </table>
                </Card>
            )}
            <Card title="Ajouter un dépôt">
                <form className="grid gap-3 sm:grid-cols-2" onSubmit={submit}>
                    <label className="flex flex-col text-xs font-medium text-slate-600">
                        Plateforme
                        <select
                            className="mt-1 rounded border border-slate-300 px-2 py-1 text-sm text-slate-900"
                            value={form.platform}
                            onChange={(e) => setForm({ ...form, platform: e.target.value as Platform })}
                        >
                            {PLATFORMS.map((p) => <option key={p}>{p}</option>)}
                        </select>
                    </label>
                    {field('fullName', 'Nom complet (owner/repo)', 'text', true)}
                    {field('cloneUrl', 'URL https du dépôt', 'url', true)}
                    {field('apiToken', "Jeton d'accès", 'password')}
                    {field('webhookSecret', 'Secret du webhook (généré si vide)', 'password')}
                    <div className="flex items-end">
                        <button className="rounded bg-indigo-600 px-3 py-1.5 text-sm text-white" type="submit">Enregistrer</button>
                    </div>
                </form>
            </Card>
            {created && (
                <Card title="Dépôt enregistré : configurez le webhook">
                    <p className="text-sm">
                        URL du webhook : <code>{webhookUrl(created.repository.platform, window.location.origin)}</code>
                    </p>
                    {created.webhookSecret && (
                        <p className="mt-1 text-sm">
                            Secret du webhook (affiché une seule fois) : <code>{created.webhookSecret}</code>
                        </p>
                    )}
                </Card>
            )}
        </>
    )
}
