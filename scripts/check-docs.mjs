import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync } from 'node:fs'
import { dirname, extname, isAbsolute, relative, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

/** 仓库文档门禁：只读检查可移植路径、可解析链接、提示词登记与 Agent 入口。 */
const repositoryRoot = fileURLToPath(new URL('../', import.meta.url))
const promptFields = [
    'id', 'category', 'purpose', 'version', 'model', 'owner', 'created',
    'lastEvaluated', 'effectScore', 'inputs', 'outputs', 'relatedSpec', 'notes',
]
const textExtensions = new Set([
    '.md', '.json', '.yaml', '.yml', '.toml', '.mjs', '.js', '.ts',
    '.vue', '.css', '.py', '.java', '.ps1', '.sh',
])

/** @typedef {{ file: string, line: number, message: string }} Problem */

/**
 * 禁止个人机器路径；URL、API 路由及运行时计算的路径不属于硬编码文件位置。
 * 已知机器目录覆盖常见 Unix 环境，其余根路径由 Markdown 链接检查兜底。
 * @param {string} file
 * @param {string} source
 * @returns {Problem[]}
 */
export function checkPortableText(file, source) {
    const patterns = [
        /(?:^|[^A-Za-z0-9])(?:[A-Za-z]:[\\/])/,
        /(?:^|[\s`"'(=])\\\\[^\s\\*?]+\\/,
        /file:\/\//i,
        /(?:^|[\s`"'(=])\/(?:Users|home|mnt|workspace|workspaces|tmp|private|var|opt|root|app|srv|etc|usr|bin)(?:\/|\b)/,
        /(?:^|[\s`"'(=])~[\\/]/,
    ]
    return source.split(/\r?\n/).flatMap((line, index) =>
        patterns.some(pattern => pattern.test(line))
            ? [{ file, line: index + 1, message: '包含机器绝对路径，请改用仓库相对路径或运行时定位' }]
            : [],
    )
}

/** 跳过代码示例，保留行数，避免把模板中的链接当成真实引用。 */
function withoutFences(source) {
    let fence = ''
    return source.split(/\r?\n/).map(line => {
        const marker = line.match(/^\s*(`{3,}|~{3,})/)
        if (marker) {
            if (!fence) fence = marker[1]
            else if (marker[1][0] === fence[0] && marker[1].length >= fence.length) fence = ''
            return ''
        }
        return fence ? '' : line
    }).join('\n')
}

/**
 * 检查真实 Markdown 相对链接是否存在且位于仓库内；不联网，不验证锚点与示例占位符。
 * @param {string} root
 * @param {string} file
 * @param {string} source
 * @returns {Problem[]}
 */
export function checkLocalLinks(root, file, source) {
    /** @type {Problem[]} */
    const problems = []
    const rendered = withoutFences(source)
    const links = /!?\[[^\]\n]*\]\((<[^>\n]+>|[^\s)]+)(?:\s+["'][^)]*)?\)/g
    for (const match of rendered.matchAll(links)) {
        const target = match[1].replace(/^<|>$/g, '')
        const line = rendered.slice(0, match.index).split('\n').length
        if (/^(?:https?:|mailto:|#)/i.test(target)) continue
        if (/[<>*{}…]/.test(target) || target.includes('...')) continue
        let pathPart
        try {
            pathPart = decodeURIComponent(target.split(/[?#]/)[0])
        } catch {
            problems.push({ file, line, message: '本地链接包含无效 URL 编码' })
            continue
        }
        if (!pathPart) continue
        const absolute = resolve(root, dirname(file), pathPart)
        const fromRoot = relative(root, absolute)
        if (/^[\\/]/.test(pathPart) || isAbsolute(pathPart) ||
            fromRoot === '..' || fromRoot.startsWith('../') || fromRoot.startsWith('..\\')) {
            problems.push({ file, line, message: '本地链接须相对当前文档且不能越出仓库' })
        } else if (!existsSync(absolute)) {
            problems.push({ file, line, message: '相对链接目标不存在：' + target })
        }
    }
    const headings = rendered.match(/^#\s+.+$/gm) ?? []
    if (headings.length > 1) problems.push({ file, line: 1, message: '存在多个一级标题' })
    return problems
}

/**
 * 验证简单 YAML 头的必需字段和索引，不替代完整 YAML 语义/效果数字的人工审核。
 * @param {{file: string, source: string}[]} prompts
 * @param {string} index
 * @returns {Problem[]}
 */
export function checkPromptAssets(prompts, index) {
    /** @type {Problem[]} */
    const problems = []
    const seen = new Set()
    const assets = [...index.matchAll(/\[\`(PRM-[A-Z]+-\d{3})\`\]\(([^)]+)\)/g)]
    for (const { file, source } of prompts) {
        const header = source.replace(/^\uFEFF/, '').match(/^---\r?\n([\s\S]*?)\r?\n---/)
        if (!header) {
            problems.push({ file, line: 1, message: '提示词缺少 YAML 元信息头' })
            continue
        }
        for (const field of promptFields) {
            if (!new RegExp('^' + field + ':[ \\t]*\\S', 'm').test(header[1])) {
                problems.push({ file, line: 1, message: '提示词缺少非空元信息：' + field })
            }
        }
        const id = header[1].match(/^id:\s*(\S+)/m)?.[1]
        const category = header[1].match(/^category:\s*(\S+)/m)?.[1]
        const filenameId = file.match(/\/(PRM-[A-Z]+-\d{3})-/)?.[1]
        if (id !== filenameId || !id) {
            problems.push({ file, line: 1, message: '元信息 ID 与文件名不一致' })
        }
        if (category !== file.split('/')[1] ||
            id?.split('-')[1]?.toLowerCase() !== category) {
            problems.push({ file, line: 1, message: '提示词分类与目录/编号不一致' })
        }
        if (seen.has(id)) problems.push({ file, line: 1, message: '提示词 ID 重复：' + id })
        seen.add(id)
        const registrations = assets.filter(asset => asset[1] === id)
        if (registrations.length !== 1 ||
            registrations[0][2].replace(/^\.\//, '') !== file.slice('prompts/'.length)) {
            problems.push({ file, line: 1, message: '提示词必须在 prompts/README.md 登记一次且链接匹配' })
        }
    }
    for (const asset of assets) {
        if (!seen.has(asset[1])) {
            problems.push({ file: 'prompts/README.md', line: 1, message: '清单引用不存在的提示词 ID：' + asset[1] })
        }
    }
    return problems
}

/** 从 Git 获取当前工作区受管与未忽略文件，不访问其他分支/工作树或真实环境密钥。 */
function runChecks() {
    const files = [...new Set(execFileSync('git', [
        'ls-files', '-z', '--cached', '--others', '--exclude-standard',
    ], { cwd: repositoryRoot, encoding: 'utf8' }).split('\0').filter(Boolean))]
        .map(file => file.replaceAll('\\', '/'))
        .filter(file => existsSync(resolve(repositoryRoot, file)))
    const sources = files.filter(file =>
        (textExtensions.has(extname(file)) || file === 'Makefile') &&
        !file.endsWith('package-lock.json'),
    ).map(file => ({ file, source: readFileSync(resolve(repositoryRoot, file), 'utf8') }))
    /** @type {Problem[]} */
    const problems = []
    for (const entry of sources) {
        problems.push(...checkPortableText(entry.file, entry.source))
        if (entry.file.endsWith('.md')) {
            problems.push(...checkLocalLinks(repositoryRoot, entry.file, entry.source))
        }
    }
    const index = sources.find(entry => entry.file === 'prompts/README.md')?.source ?? ''
    const prompts = sources.filter(entry => /^prompts\/(analysis|codegen|review|test)\/PRM-.*\.md$/.test(entry.file))
    problems.push(...checkPromptAssets(prompts, index))
    const required = [
        'AGENTS.md', 'CLAUDE.md', '.github/copilot-instructions.md',
        'apps/AGENTS.md', 'services/AGENTS.md', 'data-plane/AGENTS.md',
        'docs/AGENTS.md', 'specs/AGENTS.md', 'contracts/AGENTS.md', 'scripts/AGENTS.md',
        'docs/项目现状与开发导航.md', 'docs/09-协作规范/08-任务拆解与Agent交接.md',
        'docs/10-过程记录/AI使用日志.md', 'docs/10-过程记录/合并记录.md',
    ]
    for (const file of required) {
        if (!files.includes(file)) problems.push({ file, line: 1, message: '缺少规范入口/证据台账' })
    }
    for (const file of files) {
        if (/^(pnpm-lock\.yaml|pnpm-workspace\.yaml|yarn\.lock)$/.test(file)) {
            problems.push({ file, line: 1, message: '本仓库统一 npm，不引入另一套包管理配置/锁文件' })
        }
    }
    for (const problem of problems) {
        console.error(problem.file + ':' + problem.line + ' ' + problem.message)
    }
    console.log('检查 ' + sources.length + ' 个文本文件、' + prompts.length + ' 份提示词；发现 ' + problems.length + ' 个问题。')
    process.exitCode = problems.length ? 1 : 0
}

// 导入时仅暴露检查函数供测试，直接执行时运行仓库检查。
if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) runChecks()
