/**
 * 首页静态内容。
 * 当前为演示数据；接入后端后替换为 search-service / stats-service 的接口结果
 * （契约见 contracts/openapi/）。
 */

export interface Metric {
    label: string
    value: number
}

export const metrics: Metric[] = [
    { label: '收录成果 Outputs', value: 128640 },
    { label: '收录学者 Scholars', value: 24318 },
    { label: '共建机构 Institutions', value: 3206 },
    { label: '学科领域 Fields', value: 118 },
]

export interface FieldItem {
    code: string
    name: string
    count: string
}

export const fields: FieldItem[] = [
    { code: '0812', name: '计算机科学与技术', count: '24,180' },
    { code: '0701', name: '数学', count: '15,402' },
    { code: '0702', name: '物理学', count: '13,867' },
    { code: '0703', name: '化学', count: '11,245' },
    { code: '0805', name: '材料科学与工程', count: '10,913' },
    { code: '0710', name: '生物学', count: '9,640' },
    { code: '1002', name: '临床医学', count: '8,377' },
    { code: '0809', name: '电子科学与技术', count: '7,512' },
]

export interface OutputCard {
    id: string
    tag: string
    serial: string
    title: string
    meta: string[]
}

export const latestOutputs: OutputCard[] = [
    {
        id: 'OP2026091201',
        tag: '论文 / Paper',
        serial: '10.1234/asp.2026.0112',
        title: '面向多源异构学术数据的实体消歧方法',
        meta: ['张明 等', '清华大学', '2026', '被引 128'],
    },
    {
        id: 'OP2026050807',
        tag: '专利 / Patent',
        serial: 'CN202610234567.8',
        title: '一种学术成果知识图谱的构建装置及方法',
        meta: ['李华', '浙江大学', '2025', '已授权'],
    },
    {
        id: 'OP2024110322',
        tag: '项目 / Project',
        serial: '62172xxx',
        title: '大规模学术数据增量更新机制研究（国家自然科学基金面上项目）',
        meta: ['王强', '北京航空航天大学', '2024–2027'],
    },
    {
        id: 'OP2025091503',
        tag: '获奖 / Award',
        serial: '省部级 · 二等',
        title: '中国电子学会科学技术奖 · 二等奖',
        meta: ['赵磊 等', '中国电子学会', '2025'],
    },
]

export interface StatEntry {
    key: string
    title: string
    desc: string
    to: string
}

export const statEntries: StatEntry[] = [
    {
        key: 'Rankings',
        title: '机构成果分类排名',
        desc: '按学科领域统计机构成果数量与质量指标，支持年度与领域筛选。',
        to: '/stats/institutions',
    },
    {
        key: 'Network',
        title: '专家合作网络',
        desc: '基于合著关系构建交互式图谱：按领域 / 机构筛选、最短合作路径、中心度指标。',
        to: '/stats/network',
    },
    {
        key: 'Trends',
        title: '领域热点时序',
        desc: '关键词共现与主题演化趋势，支持热点主题演变与下阶段趋势外推。',
        to: '/stats/trends',
    },
]

export interface PageEntry {
    route: string
    name: string
    note: string
    done?: boolean
}

export const pageIndex: PageEntry[] = [
    { route: '/', name: '总览', note: '平台指标、热门领域、最新成果、全部入口', done: true },
    { route: '/archive/outputs', name: '档案 · 成果检索', note: '关键词 + 分面过滤 + 排序 + 分页（筛选条件同步 URL）' },
    { route: '/archive/scholars', name: '档案 · 学者目录', note: '按姓名、机构、领域检索科研人员' },
    { route: '/archive/scholars/S0000123', name: '档案 · 学者门户', note: '基本信息、指标卡、分类成果、合作网络入口' },
    { route: '/archive/outputs/OP2026091201', name: '档案 · 成果详情', note: '作者与机构、领域、引用、相关推荐、纠错入口' },
    { route: '/archive/scholars/S0000123/claim', name: '档案 · 认领申请', note: '身份校验 → 成果勾选 → 材料上传 → 进度查看' },
    { route: '/stats', name: '统计分析', note: '总览、机构排名、领域趋势与合作网络四个子页，范围写入地址栏' },
    { route: '/workbench/claims', name: '工作台 · 我的申请', note: '申请进度、补交材料与申诉' },
    { route: '/workbench/profile', name: '工作台 · 门户维护', note: '维护本人门户档案' },
    { route: '/workbench/admin/collection', name: '工作台 · 采集任务', note: '任务创建、进度与状态机、停止 / 重试' },
    { route: '/workbench/admin/claims', name: '工作台 · 认领审核', note: '待审列表、证据核验、通过 / 驳回（含理由）' },
    { route: '/workbench/admin/governance', name: '工作台 · 数据治理', note: '可疑合并审核、机构别名维护、数据质量看板' },
    { route: '/workbench/admin/audit', name: '工作台 · 审计记录', note: '管理操作全量留痕与检索' },
    { route: '/workbench/admin/access', name: '工作台 · 权限范围', note: '授权与回收、版本与审计' },
    { route: '/docs', name: '能力目录', note: '由 contracts/openapi 聚合生成' },
]

export interface NavItem {
    to: string
    en: string
    cn: string
}

export const navItems: NavItem[] = [
    { to: '/', en: 'Index', cn: '总览' },
    { to: '/archive/outputs', en: 'Archive', cn: '档案' },
    { to: '/stats', en: 'Stats', cn: '统计' },
    { to: '/workbench', en: 'Workbench', cn: '工作台' },
]
