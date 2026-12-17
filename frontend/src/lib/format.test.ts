import { describe, expect, it } from 'vitest'
import type { Finding } from '../api/types'
import { duration, groupByFile, isActive, location, pageCount, percent, shortSha } from './format'

const finding = (over: Partial<Finding>): Finding => ({
    id: 1, source: 'PMD', category: 'STYLE', severity: 'MINOR', title: 't', inDiff: true, ...over,
})

describe('format', () => {
    it('computes a duration as minutes and seconds', () => {
        expect(duration('2026-12-01T10:00:00Z', '2026-12-01T10:03:12Z')).toBe('3m12')
        expect(duration('2026-12-01T10:00:00Z', '2026-12-01T10:00:08Z')).toBe('0m08')
    })

    it('shows a dash when a date is missing', () => {
        expect(duration(undefined, '2026-12-01T10:00:00Z')).toBe('-')
        expect(duration('2026-12-01T10:00:00Z', undefined)).toBe('-')
    })

    it('shortens a commit and formats a rate', () => {
        expect(shortSha('0123456789abcdef')).toBe('0123456')
        expect(percent(0.126)).toBe('13 %')
    })

    it('knows which statuses are still active', () => {
        expect(isActive('QUEUED')).toBe(true)
        expect(isActive('RUNNING')).toBe(true)
        expect(isActive('DONE')).toBe(false)
        expect(isActive('FAILED')).toBe(false)
    })

    it('writes the location with or without a line', () => {
        expect(location(finding({ filePath: 'A.java', lineStart: 4 }))).toBe('A.java:4')
        expect(location(finding({ filePath: 'A.java' }))).toBe('A.java')
        expect(location(finding({}))).toBe('-')
    })

    it('groups findings by file in arrival order', () => {
        const groups = groupByFile([
            finding({ id: 1, filePath: 'B.java' }), finding({ id: 2, filePath: 'A.java' }),
            finding({ id: 3, filePath: 'B.java' }), finding({ id: 4 }),
        ])
        expect(groups.map(([file, items]) => [file, items.length])).toEqual([
            ['B.java', 2], ['A.java', 1], ['(sans fichier)', 1],
        ])
    })

    it('counts at least one page', () => {
        expect(pageCount(0, 20)).toBe(1)
        expect(pageCount(41, 20)).toBe(3)
    })
})
