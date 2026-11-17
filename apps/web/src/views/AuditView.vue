<script setup lang="ts">
import { computed, ref } from 'vue'
import PageHeading from '@/components/PageHeading.vue'
import AdminNav from '@/components/AdminNav.vue'
/** 固定审计样张，查询只作用于本地数组，不接触真实人员或认领材料。 */
const query = ref('')
const kind = ref('')
const selectedId = ref('A-001')
const events = [
    {
        id: 'A-001',
        time: '2026-11-01T08:10:00Z',
        actor: '样例采集管理员',
        kind: '采集管理',
        action: '停止任务',
        object: 'DEMO-T003',
        result: '成功样例',
        reason: '人工停止演示任务',
        trace: 'DEMO-TRACE-001',
    },
    {
        id: 'A-002',
        time: '2026-11-01T08:00:00Z',
        actor: '样例审核管理员',
        kind: '认领审核',
        action: '驳回申请',
        object: 'DEMO-C004',
        result: '成功样例',
        reason: '证明信息与目标档案不一致',
        trace: 'DEMO-TRACE-002',
    },
    {
        id: 'A-003',
        time: '2026-11-01T07:45:00Z',
        actor: '样例治理管理员',
        kind: '数据治理',
        action: '查看影响预览',
        object: 'G-001',
        result: '只读预览',
        reason: '核对候选记录关联范围',
        trace: 'DEMO-TRACE-003',
    },
    {
        id: 'A-004',
        time: '2026-11-01T07:30:00Z',
        actor: '样例权限管理员',
        kind: '权限配置',
        action: '查看角色范围',
        object: 'ROLE-SAMPLE',
        result: '只读预览',
        reason: '核对四类逻辑权限',
        trace: 'DEMO-TRACE-004',
    },
]
const visible = computed(() =>
    events.filter(
        (e) =>
            (!kind.value || kind.value === e.kind) &&
            (!query.value || [e.id, e.actor, e.object, e.action].join(' ').includes(query.value)),
    ),
)
const selected = computed(() => visible.value.find((e) => e.id === selectedId.value) ?? visible.value[0])
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="AUDIT / 10"
            en="OPERATION RECORDS"
            title="每一次操作，都有依据"
            description="按对象与操作类型定位记录，核对结果、时间与追踪标识。"
        /><AdminNav />
        <div class="filter-bar">
            <div>
                <label for="audit-query">操作人、对象或动作</label
                ><input id="audit-query" v-model="query" type="search" placeholder="如 DEMO-T003" />
            </div>
            <div>
                <label for="audit-kind">操作类型</label
                ><select id="audit-kind" v-model="kind">
                    <option value="">全部类型</option>
                    <option v-for="k in ['采集管理', '认领审核', '数据治理', '权限配置']" :key="k">
                        {{ k }}
                    </option>
                </select>
            </div>
        </div>
        <p class="fine-print">
            下列为固定审计设计样张，与其他页面的本地预览互不写入。时间以 UTC 显示；不展示凭据或材料内容。
        </p>
        <div class="table-scroll" tabindex="0" aria-label="审计记录，可横向滚动">
            <table class="data-table">
                <caption class="sr-only">
                    虚构管理操作记录
                </caption>
                <thead>
                    <tr>
                        <th>记录</th>
                        <th>UTC 时间</th>
                        <th>操作人</th>
                        <th>操作</th>
                        <th>对象</th>
                        <th>结果</th>
                        <th>详情</th>
                    </tr>
                </thead>
                <tbody>
                    <tr v-for="e in visible" :key="e.id">
                        <td class="mono">{{ e.id }}</td>
                        <td class="mono">
                            <time :datetime="e.time">{{ e.time }}</time>
                        </td>
                        <td>{{ e.actor }}</td>
                        <td>{{ e.action }}</td>
                        <td class="mono">{{ e.object }}</td>
                        <td>{{ e.result }}</td>
                        <td>
                            <button
                                type="button"
                                class="secondary-button"
                                :aria-pressed="selected?.id === e.id"
                                @click="selectedId = e.id"
                            >
                                查看
                            </button>
                        </td>
                    </tr>
                </tbody>
            </table>
        </div>
        <div v-if="!visible.length" class="empty-state" role="status">
            <h2>没有符合条件的样例记录</h2>
            <p>调整关键词或操作类型继续查看。</p>
        </div>
        <section v-else-if="selected" class="content-panel audit-detail">
            <span class="eyebrow">{{ selected.id }} / RECORD DETAIL</span>
            <h2>{{ selected.action }}</h2>
            <dl class="summary-list">
                <div>
                    <dt>操作依据</dt>
                    <dd>{{ selected.reason }}</dd>
                </div>
                <div>
                    <dt>追踪标识</dt>
                    <dd class="mono">{{ selected.trace }}</dd>
                </div>
                <div>
                    <dt>对象与结果</dt>
                    <dd>{{ selected.object }} / {{ selected.result }}</dd>
                </div>
            </dl>
        </section>
    </div>
</template>
