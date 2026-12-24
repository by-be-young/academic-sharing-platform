<script setup lang="ts">
/**
 * 认领材料上传组件：校验单件 5 MB / 合计 20 MB 与 PDF、JPG、PNG 类型，逐件调用服务端上传接口。
 * 只保存服务端返回的材料引用与元信息；不生成公开地址，不绕过服务端签名与字节校验。
 */
import { ref } from 'vue'
import { toApiError } from '@/api/client'
import { uploadOne } from '@/api/task'
import type { Evidence } from '@/api/contract'

const props = withDefaults(
    defineProps<{
        evidence: Evidence[]
        disabled?: boolean
    }>(),
    { disabled: false },
)

const emit = defineEmits<{
    'update:evidence': [value: Evidence[]]
    busy: [value: boolean]
    error: [message: string]
}>()

const MAX_FILE_BYTES = 5_000_000
const MAX_TOTAL_BYTES = 20_000_000
const ALLOWED_MEDIA = ['application/pdf', 'image/jpeg', 'image/png']
const ALLOWED_EXT = /\.(pdf|jpe?g|png)$/i

const uploading = ref(false)
const message = ref('')

function isAllowed(file: File): boolean {
    if (file.type) return ALLOWED_MEDIA.includes(file.type)
    return ALLOWED_EXT.test(file.name)
}

function fail(text: string): void {
    message.value = text
    emit('error', text)
}

function describe(error: unknown): string {
    const apiError = toApiError(error, '材料上传失败')
    const trace = apiError.traceId ? `（traceId: ${apiError.traceId}）` : ''
    if (apiError.isUnauthorized) return `请先登录后再上传材料${trace}`
    if (apiError.status === 413) return `材料单件不得超过 5,000,000 字节${trace}`
    if (apiError.status === 415) return `仅支持真实 PDF / JPG / PNG 文件${trace}`
    if (apiError.isConflict) return `相同幂等键的请求载荷不一致或仍在处理，请重试${trace}`
    return `${apiError.message || '材料上传失败'}${trace}`
}

function totalBytes(list: Evidence[]): number {
    return list.reduce((sum, item) => sum + item.sizeBytes, 0)
}

async function pickFiles(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement
    const files = Array.from(input.files ?? [])
    input.value = ''
    if (!files.length || uploading.value || props.disabled) return
    message.value = ''
    const invalidType = files.find((file) => !isAllowed(file))
    if (invalidType) {
        fail('材料仅支持 PDF / JPG / PNG，且实际格式由服务端校验。')
        return
    }
    const oversized = files.find((file) => file.size > MAX_FILE_BYTES)
    if (oversized) {
        fail('材料单件不得超过 5,000,000 字节。')
        return
    }
    const nextTotal = totalBytes(props.evidence) + files.reduce((sum, file) => sum + file.size, 0)
    if (nextTotal > MAX_TOTAL_BYTES) {
        fail('同一申请的材料总量不得超过 20,000,000 字节。')
        return
    }
    uploading.value = true
    emit('busy', true)
    const base = [...props.evidence]
    const added: Evidence[] = []
    try {
        for (const file of files) {
            const uploaded = await uploadOne(file)
            added.push(uploaded)
            emit('update:evidence', [...base, ...added])
        }
    } catch (error) {
        const text = describe(error)
        fail(text)
    } finally {
        uploading.value = false
        emit('busy', false)
    }
}

function remove(index: number): void {
    const next = props.evidence.filter((_, position) => position !== index)
    emit('update:evidence', next)
}
</script>
<template>
    <div class="evidence-uploader">
        <div class="upload-zone">
            <span class="empty-symbol" aria-hidden="true">↑</span>
            <strong>上传认领证明材料</strong>
            <p>PDF / JPG / PNG · 单件 ≤ 5,000,000 字节 · 同一申请合计 ≤ 20,000,000 字节</p>
            <div class="button-row">
                <label class="file-picker">
                    选择文件<input
                        type="file"
                        accept=".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png"
                        multiple
                        :disabled="disabled || uploading"
                        @change="pickFiles"
                    />
                </label>
            </div>
        </div>
        <p v-if="uploading" class="notice" role="status">正在上传材料，请稍候……</p>
        <p v-if="message" class="form-error" role="alert">{{ message }}</p>
        <p v-if="evidence.length" class="fine-print">
            已关联 {{ evidence.length }} 份材料，合计 {{ totalBytes(evidence) }} 字节；材料通过服务端私有存储，仅返回材料引用。
        </p>
        <ul v-if="evidence.length" class="evidence-list">
            <li v-for="(item, index) in evidence" :key="item.id">
                <span>
                    <strong class="mono">#{{ item.id }}</strong>
                    <small>{{ item.mediaType }} · {{ item.sizeBytes }} 字节</small>
                </span>
                <button
                    type="button"
                    class="icon-button"
                    :aria-label="`移除材料 ${item.id}`"
                    :disabled="disabled || uploading"
                    @click="remove(index)"
                >
                    ×
                </button>
            </li>
        </ul>
    </div>
</template>
