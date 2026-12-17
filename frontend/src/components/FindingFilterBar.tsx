import type { FindingFilters } from '../api/types'
import { CATEGORIES, SEVERITIES, SOURCES } from '../api/types'
import { CATEGORY_LABEL, SEVERITY_LABEL } from '../lib/format'
import type { useUrlState } from '../lib/hooks'
import { CheckGroup, Select } from './Ui'

type UrlState = ReturnType<typeof useUrlState>

/** Les filtres lus dans l'adresse de la page. */
export function readFindingFilters(url: UrlState): FindingFilters {
    const flagged = url.get('flagged')
    return {
        category: url.getAll('category') as FindingFilters['category'],
        severity: url.getAll('severity') as FindingFilters['severity'],
        source: url.getAll('source'),
        flagged: flagged === '' ? undefined : flagged === 'true',
        page: url.getNumber('page') ?? 0,
    }
}

/** Les filtres cumulables d'un écran de problèmes, gardés dans l'adresse. */
export default function FindingFilterBar({ url }: { url: UrlState }) {
    return (
        <div className="flex flex-wrap items-start gap-x-8 gap-y-3 rounded-lg border border-slate-200 bg-white p-4">
            <CheckGroup
                label="Catégorie"
                values={url.getAll('category')}
                onChange={(v) => url.set('category', v)}
                options={CATEGORIES.map((c) => ({ value: c, label: CATEGORY_LABEL[c] }))}
            />
            <CheckGroup
                label="Gravité"
                values={url.getAll('severity')}
                onChange={(v) => url.set('severity', v)}
                options={SEVERITIES.map((s) => ({ value: s, label: SEVERITY_LABEL[s] }))}
            />
            <CheckGroup
                label="Source"
                values={url.getAll('source')}
                onChange={(v) => url.set('source', v)}
                options={SOURCES.map((s) => ({ value: s, label: s }))}
            />
            <Select
                label="Signalement"
                value={url.get('flagged')}
                onChange={(v) => url.set('flagged', v)}
                options={[{ value: 'true', label: 'Flaggés' }, { value: 'false', label: 'Non flaggés' }]}
            />
        </div>
    )
}
