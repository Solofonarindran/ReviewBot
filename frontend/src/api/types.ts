export type Platform = 'GITHUB' | 'GITLAB' | 'BITBUCKET'
export type Verdict = 'PENDING' | 'APPROVED' | 'TO_FIX' | 'BLOCKING'
export type ReviewStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED' | 'CANCELLED'
export type Severity = 'BLOCKING' | 'MAJOR' | 'MINOR' | 'INFO'
export type Category = 'BUG' | 'STYLE' | 'SECURITY' | 'COVERAGE' | 'DOC' | 'CODE'
export type Tool =
    | 'JAVADOC' | 'JUNIT' | 'CHECKSTYLE' | 'PMD' | 'SPOTBUGS' | 'ERRORPRONE' | 'JACOCO' | 'LLM'
export type RunStatus = 'OK' | 'FAILED' | 'SKIPPED' | 'TIMEOUT'

export const PLATFORMS: Platform[] = ['GITHUB', 'GITLAB', 'BITBUCKET']
export const VERDICTS: Verdict[] = ['APPROVED', 'TO_FIX', 'BLOCKING']
export const SEVERITIES: Severity[] = ['BLOCKING', 'MAJOR', 'MINOR', 'INFO']
export const CATEGORIES: Category[] = ['BUG', 'STYLE', 'SECURITY', 'COVERAGE', 'DOC', 'CODE']
export const SOURCES: string[] = [
    'CHECKSTYLE', 'PMD', 'SPOTBUGS', 'ERRORPRONE', 'JAVADOC', 'JUNIT', 'JACOCO', 'LLM',
]

export interface Page<T> {
    items: T[]
    page: number
    size: number
    total: number
}

export interface Review {
    id: number
    repositoryId: number
    prNumber: string
    prTitle: string
    prAuthor: string
    status: ReviewStatus
    verdict: Verdict
    blockingCount: number
    majorCount: number
    minorCount: number
    coverageChangedLines?: number
    queuedAt: string
    startedAt?: string
    finishedAt?: string
}

export interface Run {
    id: number
    tool: Tool
    status: RunStatus
    findingsCount: number
    durationMs?: number
    errorMessage?: string
    startedAt?: string
    finishedAt?: string
}

export interface ReviewDetail {
    review: Review
    sourceBranch: string
    targetBranch: string
    headCommitSha: string
    errorMessage?: string
    runs: Run[]
    findingsBySeverity: Partial<Record<Severity, number>>
}

export interface FlagInfo {
    flaggedBy: string
    reason?: string
    flaggedAt: string
}

export interface Finding {
    id: number
    reviewId?: number
    source: string
    ruleId?: string
    category: Category
    severity: Severity
    filePath?: string
    lineStart?: number
    lineEnd?: number
    title: string
    message?: string
    suggestion?: string
    inDiff: boolean
    mergedIntoId?: number
    flag?: FlagInfo
}

export interface Repository {
    id: number
    platform: Platform
    fullName: string
    cloneUrl: string
    enabled: boolean
    hasApiToken: boolean
    createdAt: string
    updatedAt: string
}

export interface RegisteredRepository {
    repository: Repository
    webhookSecret?: string
}

export interface RegisterRepositoryRequest {
    platform: Platform
    fullName: string
    cloneUrl: string
    apiToken?: string
    webhookSecret?: string
}

export interface ConnectionTest {
    ok: boolean
    message: string
}

export interface FalsePositiveStat {
    source: string
    findings: number
    flagged: number
    rate: number
}

export interface SystemStatus {
    queue: { queued: number; running: number; failed: number; maxConcurrency: number }
    recentFailures: { reviewId: number; repository: string; prNumber: string; message: string; at: string }[]
    llm: { enabled: boolean; state: string }
    sandbox: { available: boolean; state: string }
    database: { ok: boolean }
}

export interface ReviewFilters {
    repositoryId?: number
    platform?: Platform
    verdict?: Verdict
    days?: number
    q?: string
    page?: number
    size?: number
}

export interface FindingFilters {
    repositoryId?: number
    category?: Category[]
    severity?: Severity[]
    source?: string[]
    flagged?: boolean
    page?: number
    size?: number
}
