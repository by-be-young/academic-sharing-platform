<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import { outputs, scholars, outputTypes, fields, fieldName } from '@/data/demo'
/** 只展示虚构小样本及固定分析样张，不在浏览器实现统计服务或预测算法。 */
const year = ref('')
const field = ref('')
const tab = ref('overview')
const node = ref('S001')
const networkField = ref('')
const networkInstitution = ref('')
const pathState = ref('available')
const graphScholars = computed(() =>
    scholars.filter(
        (s) =>
            (!networkField.value || s.field === networkField.value) &&
            (!networkInstitution.value || s.institution.startsWith(networkInstitution.value)),
    ),
)
const graphIds = computed(() => new Set(graphScholars.value.map((s) => s.id)))
const snapshot = ref('ready')
const records = computed(() =>
    outputs.filter(
        (o) => (!year.value || String(o.year) === year.value) && (!field.value || o.field === field.value),
    ),
)
const byType = computed(() =>
    outputTypes.map((t) => ({ ...t, count: records.value.filter((o) => o.type === t.value).length })),
)
const byYear = computed(() =>
    [2023, 2024, 2025, 2026].map((y) => ({
        year: y,
        count: records.value.filter((o) => o.year === y).length,
    })),
)
const tabs = [
    { id: 'overview', label: '统计总览' },
    { id: 'network', label: '合作网络' },
    { id: 'topics', label: '领域热点' },
]
const positions = [
    { id: 'S001', x: 190, y: 155 },
    { id: 'S002', x: 410, y: 85 },
    { id: 'S003', x: 400, y: 260 },
    { id: 'S004', x: 610, y: 210 },
]
const edges = computed(() =>
    positions.flatMap((a, i) =>
        positions
            .slice(i + 1)
            .filter((b) => outputs.some((o) => o.authors.includes(a.id) && o.authors.includes(b.id)))
            .map((b) => ({ a, b, key: a.id + b.id })),
    ),
)
const selected = computed(() => scholars.find((s) => s.id === node.value))
const peers = computed(() =>
    scholars.filter(
        (s) =>
            s.id !== node.value &&
            outputs.some((o) => o.authors.includes(node.value) && o.authors.includes(s.id)),
    ),
)
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="BRIEFING / 08"
            en="RESEARCH OBSERVATORY"
            title="研究，呈现新的轮廓"
            description="在明确的数据范围中，观察成果分布与研究之间的连接。"
        />
        <div class="filter-bar">
            <div>
                <label for="stats-year">自然年（UTC）</label
                ><select id="stats-year" v-model="year">
                    <option value="">2023—2026</option>
                    <option v-for="y in [2023, 2024, 2025, 2026]" :key="y">{{ y }}</option>
                </select>
            </div>
            <div>
                <label for="stats-field">学科范围</label
                ><select id="stats-field" v-model="field">
                    <option value="">全部学科</option>
                    <option v-for="f in fields" :key="f.code" :value="f.code">{{ f.name }}</option>
                </select>
            </div>
            <div>
                <label for="snapshot-state">快照状态预览</label
                ><select id="snapshot-state" v-model="snapshot">
                    <option value="ready">已有快照</option>
                    <option value="missing">尚未生成</option>
                    <option value="failed">刷新失败，保留上次结果</option>
                </select>
            </div>
        </div>
        <div class="snapshot-meta mono">
            虚构样例 / DEMO-01 / 口径版本 UI-01 / 样例快照 2026-11-01T00:00:00Z
        </div>
        <p v-if="snapshot === 'failed'" class="notice" role="alert">
            刷新失败。下方保留上次可用的样例快照，不代表最新数据。
        </p>
        <div v-if="snapshot === 'missing'" class="empty-state" role="status">
            <span class="empty-symbol">—</span>
            <h2>统计快照尚未生成</h2>
            <p>尚无可用结果；缺失结果不显示为 0。</p>
        </div>
        <template v-else>
            <div class="metric-strip">
                <div>
                    <span class="eyebrow">OUTPUTS</span><strong class="mono">{{ records.length }}</strong
                    ><span>项样例成果</span>
                </div>
                <div>
                    <span class="eyebrow">SCHOLARS</span
                    ><strong class="mono">{{ new Set(records.flatMap((o) => o.authors)).size }}</strong
                    ><span>位关联样例学者</span>
                </div>
                <div>
                    <span class="eyebrow">FIELDS</span
                    ><strong class="mono">{{ new Set(records.map((o) => o.field)).size }}</strong
                    ><span>个学科方向</span>
                </div>
            </div>
            <div class="pill-tabs" aria-label="分析视图">
                <button
                    v-for="t in tabs"
                    :key="t.id"
                    type="button"
                    :class="{ 'is-active': tab === t.id }"
                    :aria-pressed="tab === t.id"
                    @click="tab = t.id"
                >
                    {{ t.label }}
                </button>
            </div>
            <div v-if="tab === 'overview'" class="analytics-grid">
                <section class="content-panel">
                    <span class="eyebrow">01 / OUTPUT MIX</span>
                    <h2>成果类型分布</h2>
                    <div v-for="t in byType" :key="t.value" class="bar-row">
                        <span>{{ t.label }}</span>
                        <div class="data-bar">
                            <span
                                :style="{
                                    width: (records.length ? (t.count / records.length) * 100 : 0) + '%',
                                }"
                            />
                        </div>
                        <strong class="mono">{{ t.count }}</strong>
                    </div>
                    <p class="fine-print">四类成果分别展示；全部值来自同一筛选范围。不存在结果时显示 0。</p>
                </section>
                <section class="content-panel dark-panel">
                    <span class="eyebrow">02 / TIMELINE</span>
                    <h2>按年归档</h2>
                    <div v-for="y in byYear" :key="y.year" class="bar-row">
                        <span class="mono">{{ y.year }}</span>
                        <div class="data-bar"><span :style="{ width: (y.count / 12) * 100 + '%' }" /></div>
                        <strong class="mono">{{ y.count }}</strong>
                    </div>
                    <p class="fine-print">仅表示虚构记录数量，不能推断平台规模或研究质量。</p>
                </section>
                <section class="content-panel wide-panel">
                    <span class="eyebrow">03 / INSTITUTION RANKING</span>
                    <h2>机构分类排名 · 固定设计样张</h2>
                    <div class="table-scroll" tabindex="0" aria-label="机构排名表，可横向滚动">
                        <table class="data-table">
                            <caption class="sr-only">
                                固定的机构署名排名样张，不随上方样本过滤变化
                            </caption>
                            <thead>
                                <tr>
                                    <th>名次</th>
                                    <th>署名机构</th>
                                    <th>论文</th>
                                    <th>专利</th>
                                    <th>项目</th>
                                    <th>获奖</th>
                                    <th>合计</th>
                                </tr>
                            </thead>
                            <tbody>
                                <tr>
                                    <td>01</td>
                                    <th>样例机构甲</th>
                                    <td>4</td>
                                    <td>1</td>
                                    <td>1</td>
                                    <td>0</td>
                                    <td>6</td>
                                </tr>
                                <tr>
                                    <td>01</td>
                                    <th>样例机构乙</th>
                                    <td>3</td>
                                    <td>1</td>
                                    <td>1</td>
                                    <td>1</td>
                                    <td>6</td>
                                </tr>
                                <tr>
                                    <td>03</td>
                                    <th>样例机构丙</th>
                                    <td>2</td>
                                    <td>0</td>
                                    <td>0</td>
                                    <td>1</td>
                                    <td>3</td>
                                </tr>
                            </tbody>
                        </table>
                    </div>
                    <p class="fine-print">
                        署名单位来自成果署名关系；同一成果同一机构仅计一次，含未认领作者，同分并列。此表为独立固定样张，不能从学者当前任职机构推导。
                    </p>
                </section>
            </div>
            <div v-else-if="tab === 'network'" class="analytics-grid">
                <section class="content-panel wide-panel">
                    <span class="eyebrow">COLLABORATION / PUBLIC SAMPLE</span>
                    <h2>共同署名网络</h2>
                    <p>
                        固定全样本网络，不随上方时间、学科筛选变化。使用独立的网络领域与机构条件筛选节点；选择节点查看全样本关联，键盘可用下方学者按钮。
                    </p>
                    <div class="filter-bar">
                        <div>
                            <label for="network-field">网络领域</label
                            ><select id="network-field" v-model="networkField">
                                <option value="">全部领域</option>
                                <option v-for="f in fields" :key="f.code" :value="f.code">
                                    {{ f.name }}
                                </option>
                            </select>
                        </div>
                        <div>
                            <label for="network-institution">学者机构（样例当前信息）</label
                            ><select id="network-institution" v-model="networkInstitution">
                                <option value="">全部机构</option>
                                <option>示例大学</option>
                                <option>示例研究院</option>
                            </select>
                        </div>
                    </div>
                    <p v-if="!graphScholars.length" class="notice" role="status">
                        当前范围没有网络节点，请调整领域或机构。
                    </p>
                    <svg
                        class="network-figure"
                        viewBox="0 0 800 340"
                        role="img"
                        aria-label="四位虚构学者在全样本中的共同署名网络，关联可通过下方按钮查看"
                    >
                        <line
                            v-for="e in edges.filter((e) => graphIds.has(e.a.id) && graphIds.has(e.b.id))"
                            :key="e.key"
                            :x1="e.a.x"
                            :y1="e.a.y"
                            :x2="e.b.x"
                            :y2="e.b.y"
                            stroke="currentColor"
                            stroke-width="2"
                        />
                        <g v-for="p in positions.filter((p) => graphIds.has(p.id))" :key="p.id">
                            <circle :cx="p.x" :cy="p.y" r="20" :class="{ 'is-current': node === p.id }" />
                            <text :x="p.x" :y="p.y + 44" text-anchor="middle">
                                {{ scholars.find((s) => s.id === p.id)?.name }}
                            </text>
                        </g>
                    </svg>
                    <div class="pill-tabs">
                        <button
                            v-for="s in graphScholars"
                            :key="s.id"
                            type="button"
                            :aria-pressed="node === s.id"
                            :class="{ 'is-active': node === s.id }"
                            @click="node = s.id"
                        >
                            {{ s.name }}
                        </button>
                    </div>
                    <div class="notice" aria-live="polite">
                        <strong>{{ selected?.name }} · {{ fieldName(selected?.field ?? '') }}</strong>
                        <p>
                            共同署名关联：<RouterLink
                                v-for="s in peers"
                                :key="s.id"
                                :to="'/scholars/' + s.id"
                                class="text-link"
                                >{{ s.name }}　</RouterLink
                            ><span v-if="!peers.length">当前样本无共同署名关联</span>
                        </p>
                    </div>
                    <p class="fine-print">
                        当前全样本关联不随局部视图筛选变化。节点度中心度口径为邻居数 / (节点总数 -
                        1)，单节点图按规范置 0；真实分析以服务发布结果为准。
                    </p>
                </section>

                <section class="content-panel wide-panel">
                    <span class="eyebrow">PATH & CENTRALITY / DESIGN SAMPLE</span>
                    <h2>合作路径与结构指标</h2>
                    <div class="filter-bar">
                        <div>
                            <label for="path-state">路径结果样张</label
                            ><select id="path-state" v-model="pathState">
                                <option value="available">林知远 → 沈序：示例路径</option>
                                <option value="none">无路径状态</option>
                                <option value="same">起止节点相同</option>
                            </select>
                        </div>
                    </div>
                    <p v-if="pathState === 'available'" class="notice" role="status">
                        固定全样本路径：林知远 → 周以宁 → 沈序，共 2
                        条合作边。路径选择只展示设计样张，不运行最短路径服务。
                    </p>
                    <p v-else-if="pathState === 'none'" class="notice" role="status">
                        在当前范围内未找到合作路径。可扩大范围后重试；无路径不等于网络加载失败。
                    </p>
                    <p v-else class="notice" role="status">
                        起止学者相同，路径长度为 0，无需寻找合作中间人。
                    </p>
                    <dl class="summary-list">
                        <div>
                            <dt>当前节点</dt>
                            <dd>{{ selected?.name }}</dd>
                        </div>
                        <div>
                            <dt>全样本邻居数</dt>
                            <dd class="mono">{{ peers.length }}</dd>
                        </div>
                        <div>
                            <dt>度中心度样例</dt>
                            <dd class="mono">
                                {{ (peers.length / (scholars.length - 1)).toFixed(3) }} / N={{
                                    scholars.length
                                }}
                            </dd>
                        </div>
                    </dl>
                </section>
            </div>
            <div v-else class="analytics-grid">
                <section class="content-panel">
                    <span class="eyebrow">TOPIC EVOLUTION</span>
                    <h2>主题演变 · 固定样张</h2>
                    <ol class="timeline">
                        <li class="is-done"><strong>2024 · 图模型与优化</strong><span>历史观测样例</span></li>
                        <li class="is-done"><strong>2025 · 开放学术数据</strong><span>历史观测样例</span></li>
                        <li class="is-done">
                            <strong>2026 · 知识组织与实体关联</strong><span>历史观测样例</span>
                        </li>
                        <li><strong>2027 · 预测区间</strong><span>未生成预测，不展示估计值</span></li>
                    </ol>
                </section>
                <section class="content-panel dark-panel">
                    <span class="eyebrow">METHOD & SCOPE</span>
                    <h2>将观察与预测分开</h2>
                    <p>热点按同一领域与 UTC 自然年窗口展示，缺少上一期时明确标注“无基期”。</p>
                    <p>预测使用独立区段、标签与验证说明；没有已发布模型结果时不填造趋势与置信范围。</p>
                    <RouterLink class="text-link" to="/search?field=0812">浏览计算机学科样例 →</RouterLink>
                </section>
            </div>
        </template>
    </div>
</template>
