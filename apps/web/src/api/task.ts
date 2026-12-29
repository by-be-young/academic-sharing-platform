import { ref } from 'vue'
import { ApiError, request } from './client'
import { uploadClaimEvidence } from './workbench'

export type ErrorScope = 'default' | 'login' | 'register'

function rateLimited(prefix: string, error: ApiError): string {
    return error.retryAfter && error.retryAfter > 0
        ? `${prefix}，请在 ${error.retryAfter} 秒后重试`
        : `${prefix}，请稍后重试`
}

/** 统一把接口错误转成面客中文提示；登录与注册按语义分别提示，避免把凭证错误说成会话失效。 */
export function describeError(e: unknown, scope: ErrorScope = 'default'): string {
    if (e instanceof ApiError) {
        if (scope === 'login') {
            if (e.status === 400) return '请输入正确的账号和密码'
            if (e.status === 401) return '账号或密码不正确，请检查后重试'
            if (e.status === 403) return '当前账号不可用，请联系管理员'
            if (e.status === 429) return rateLimited('登录尝试过于频繁', e)
        }
        if (scope === 'register') {
            if (e.status === 400) return '账号或密码不符合要求，请按提示修改后重试'
            if (e.status === 403) return '当前未开放自助注册'
            if (e.status === 409) return '该账号已被注册，换一个账号名或直接登录'
            if (e.status === 429) return rateLimited('注册尝试过于频繁', e)
        }
        if (e.status === 401) return '登录状态已失效，请重新登录'
        if (e.status === 403) return '403 当前账号没有操作权限'
        if (e.status === 409) return '409 状态已变化，请刷新后重新核对'
        if (e.status === 429) return rateLimited('操作过于频繁', e)
        return e.message || '请求失败，请重试'
    }
    return e instanceof Error ? e.message : '请求失败，请重试'
}

/** 一次只允许一次写入；冲突时要求重新加载版本，不自动重放。 */
export function useTask() {
    const busy = ref(false)
    const message = ref('')
    const failed = ref(false)
    const error = ref<unknown>(null)
    async function run(job: () => Promise<void>, scope: ErrorScope = 'default') {
        if (busy.value) return
        busy.value = true
        failed.value = false
        error.value = null
        message.value = ''
        try {
            await job()
        } catch (e) {
            failed.value = true
            error.value = e
            message.value = describeError(e, scope)
        } finally {
            busy.value = false
        }
    }
    return { busy, message, failed, error, run }
}

/** 同一文件对象在提交失败重试时复用已成功引用，避免重复上传。 */
const uploaded = new WeakMap<File, string>()

/** 每次上传请求提交一份证明材料，可连续添加多份；单件上限 5 MB，合计上限 20 MB。 */
export async function upload(files: File[]) {
    if (files.some(f => !['application/pdf','image/jpeg','image/png'].includes(f.type) || !f.size))
        throw new Error('请选择非空 PDF、JPG 或 PNG')
    if (files.some(f => f.size > 5_000_000))
        throw new Error('单件上限 5 MB')
    if (files.reduce((sum, file) => sum + file.size, 0) > 20_000_000)
        throw new Error('证明材料合计上限 20 MB')
    const ids: string[] = []
    for (const file of files) {
        const previous = uploaded.get(file)
        if (previous) {
            ids.push(previous)
            continue
        }
        const body = new FormData()
        body.append('file', file)
        const id = (await uploadClaimEvidence(body)).id
        uploaded.set(file, id)
        ids.push(id)
    }
    return ids
}

/** 材料经鉴权网关下载，页面不保存永久地址。 */
export async function download(id: string) {
    const blob = await request<Blob>('/api/v1/claim-evidence/' + encodeURIComponent(id), { binary: true })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = id
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
