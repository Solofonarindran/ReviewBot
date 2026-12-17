import { api } from '../api/client'
import { Card, ErrorBox, Loading } from '../components/Ui'
import { formatDate } from '../lib/format'
import { useLoad } from '../lib/hooks'

function Dot({ ok }: { ok: boolean }) {
    return <span className={ok ? 'text-green-700' : 'text-red-700'}>{ok ? '[OK]' : '[KO]'}</span>
}

export default function StatusPage() {
    const status = useLoad(() => api.systemStatus(), [], 5000)
    if (status.error) return <ErrorBox message={status.error} />
    if (!status.data) return <Loading loading />
    const s = status.data
    return (
        <>
            <h1 className="text-xl font-semibold">État du système</h1>
            <Card>
                <p className="flex flex-wrap gap-x-8 text-sm">
                    <span>LLM : <Dot ok={s.llm.enabled} /> {s.llm.state}</span>
                    <span>Sandbox : <Dot ok={s.sandbox.available} /> {s.sandbox.state}</span>
                    <span>Base : <Dot ok={s.database.ok} /></span>
                </p>
            </Card>
            <Card title="File d'attente">
                <p className="text-sm">
                    {s.queue.queued} en attente · {s.queue.running} en cours · {s.queue.failed} en échec ·
                    concurrence max : {s.queue.maxConcurrency}
                </p>
            </Card>
            <Card title="Derniers échecs">
                {s.recentFailures.length === 0 && <p className="text-sm text-slate-500">Aucun échec récent.</p>}
                <ul className="text-sm">
                    {s.recentFailures.map((f) => (
                        <li key={f.reviewId} className="border-t border-slate-100 py-2">
                            #{f.prNumber} {f.repository} : {f.message}
                            <span className="ml-2 text-xs text-slate-500">{formatDate(f.at)}</span>
                        </li>
                    ))}
                </ul>
            </Card>
        </>
    )
}
