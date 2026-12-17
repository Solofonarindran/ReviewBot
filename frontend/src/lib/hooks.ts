import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { ApiError } from '../api/client'

export interface Loaded<T> {
    data?: T
    error?: string
    loading: boolean
    reload: () => void
}

/**
 * Charge une donnée quand les dépendances changent. Avec pollMs, la recharge régulièrement
 * (sans afficher l'indicateur de chargement) tant que le composant est affiché.
 */
export function useLoad<T>(load: () => Promise<T>, deps: unknown[], pollMs?: number): Loaded<T> {
    const [data, setData] = useState<T>()
    const [error, setError] = useState<string>()
    const [loading, setLoading] = useState(true)
    const [tick, setTick] = useState(0)
    const loader = useRef(load)
    loader.current = load

    useEffect(() => {
        let cancelled = false
        const run = (silent: boolean) => {
            if (!silent) setLoading(true)
            loader.current()
                .then((value) => { if (!cancelled) { setData(value); setError(undefined) } })
                .catch((e: unknown) => { if (!cancelled) setError(e instanceof ApiError ? e.message : String(e)) })
                .finally(() => { if (!cancelled) setLoading(false) })
        }
        run(false)
        const timer = pollMs ? window.setInterval(() => run(true), pollMs) : undefined
        return () => { cancelled = true; if (timer) window.clearInterval(timer) }
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [...deps, tick, pollMs])

    const reload = useCallback(() => setTick((t) => t + 1), [])
    return { data, error, loading, reload }
}

/** Les filtres d'un écran sont gardés dans l'adresse (?verdict=BLOCKING&page=2) : on peut la partager. */
export function useUrlState() {
    const [params, setParams] = useSearchParams()
    const get = (key: string): string => params.get(key) ?? ''
    const getAll = (key: string): string[] => params.getAll(key)
    const getNumber = (key: string): number | undefined => {
        const value = Number(params.get(key))
        return params.get(key) && Number.isFinite(value) ? value : undefined
    }
    /** Remplace une clé ; une valeur vide la retire. Changer un filtre revient à la page 0. */
    const set = (key: string, value: string | string[]) => {
        const next = new URLSearchParams(params)
        next.delete(key)
        const values = Array.isArray(value) ? value : [value]
        values.filter((v) => v !== '').forEach((v) => next.append(key, v))
        if (key !== 'page') next.delete('page')
        setParams(next, { replace: true })
    }
    return { get, getAll, getNumber, set }
}
