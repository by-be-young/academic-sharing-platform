import { ref } from 'vue'
import { ApiError, api, downloadEvidence, newIdempotencyKey } from './client'
import type { Evidence } from './contract'

/** 一次只允许一次写入；冲突时要求重新加载版本，不自动重放。 */
export function useTask() {
    const busy = ref(false)
    const message = ref('')
    const failed = ref(false)
    async function run(job: () => Promise<void>) {
        if (busy.value) return
        busy.value = true
        failed.value = false
        message.value = ''
        try {
            await job()
        } catch (e) {
            failed.value = true
            message.value = e instanceof ApiError && e.status === 401 ? '请先登录账号'
                : e instanceof ApiError && e.status === 403 ? '403 当前账号没有操作权限'
                : e instanceof ApiError && e.status === 409 ? '409 状态已变化，请刷新后重新核对'
                : e instanceof Error ? e.message : '请求失败，请重试'
        } finally {
            busy.value = false
        }
    }
    return { busy, message, failed, run }
}

/** 同一次选中的文件对象在重试时复用已成功引用，避免第二件失败后丢失首件或重复上传。 */
const uploaded = new WeakMap<File, Evidence>()

/** 上传单件材料；同一文件对象成功后再次提交直接复用服务端引用。 */
export async function uploadOne(file: File): Promise<Evidence> {
    const previous = uploaded.get(file)
    if (previous) return previous
    const evidence = await api.uploadClaimEvidence(file, newIdempotencyKey())
    uploaded.set(file, evidence)
    return evidence
}

/** 全部校验后再逐个上传；已绑定材料总量由服务端再次核对。 */
export async function upload(files: File[]): Promise<Evidence[]> {
    if (files.some((file) => !['application/pdf', 'image/jpeg', 'image/png'].includes(file.type) || !file.size)) {
        throw new Error('请选择非空 PDF、JPG 或 PNG')
    }
    if (files.some((file) => file.size > 5_000_000) || files.reduce((sum, file) => sum + file.size, 0) > 20_000_000) {
        throw new Error('单件上限 5 MB，合计上限 20 MB')
    }
    const items: Evidence[] = []
    for (const file of files) {
        items.push(await uploadOne(file))
    }
    return items
}

/** 材料经鉴权网关下载，页面不保存永久地址。 */
export async function download(id: string) {
    const file = await downloadEvidence(id)
    const link = document.createElement('a')
    link.href = URL.createObjectURL(file.blob)
    link.download = id
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}