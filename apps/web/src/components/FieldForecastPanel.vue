<script setup lang="ts">
/**
 * 领域热度预测面板：历史观测与预测分成两种图例/表格，保留方法、MAE 与基线 MAE。
 * insufficient_data 与 prediction_unavailable 分开标注，缺失预测不补零也不绘制曲线。
 */
import type { FieldForecast } from '@/api/contract'

defineProps<{ data: FieldForecast }>()

function formatMetric(value: number | null): string {
    return value === null ? '—' : value.toFixed(3)
}
</script>
<template>
    <div class="forecast-panel">
        <p v-if="data.state === 'insufficient_data'" class="notice" role="status">
            预测样本不足：至少需要 5 期训练与 3 期验证，当前不展示预测值。
        </p>
        <p v-else-if="data.state === 'prediction_unavailable'" class="notice" role="status">
            预测未通过质量门槛：MAE 不高于基线才展示，当前不展示预测值。
        </p>
        <template v-else>
            <p class="notice" role="status">
                预测方法 <strong>{{ data.method ?? '未提供' }}</strong>；MAE
                <strong class="mono">{{ formatMetric(data.mae) }}</strong>，基线 MAE
                <strong class="mono">{{ formatMetric(data.baselineMae) }}</strong>。仅当 MAE 不高于基线时展示预测。
            </p>
            <div class="comparison-grid">
                <section aria-label="历史观测">
                    <span class="eyebrow">HISTORY / 历史观测</span>
                    <table v-if="data.history.length" class="data-table">
                        <thead>
                            <tr><th>时期</th><th>成果数（历史）</th></tr>
                        </thead>
                        <tbody>
                            <tr v-for="point in data.history" :key="`history-${point.period}`">
                                <th scope="row">{{ point.period }}</th>
                                <td>{{ point.value }}</td>
                            </tr>
                        </tbody>
                    </table>
                    <p v-else class="muted">暂无历史观测期。</p>
                </section>
                <section aria-label="预测值">
                    <span class="eyebrow">FORECAST / 预测区间</span>
                    <table v-if="data.forecast.length" class="data-table">
                        <thead>
                            <tr><th>时期</th><th>预测值</th></tr>
                        </thead>
                        <tbody>
                            <tr v-for="point in data.forecast" :key="`forecast-${point.period}`">
                                <th scope="row">{{ point.period }}</th>
                                <td>{{ point.value }}</td>
                            </tr>
                        </tbody>
                    </table>
                    <p v-else class="muted">模型未给出预测点。</p>
                </section>
            </div>
        </template>
    </div>
</template>
