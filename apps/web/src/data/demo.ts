/** 界面样例：全部为虚构记录，不表示平台已采集、认证或接入任何数据源。 */
export type OutputType = 'paper' | 'patent' | 'project' | 'award'
export interface Scholar {
    id: string
    name: string
    initials: string
    institution: string
    field: string
    bio: string
    claimed: boolean
}
export interface OutputRecord {
    id: string
    type: OutputType
    title: string
    englishTitle: string
    field: string
    year: number
    date: string
    authors: string[]
    citations: number
    venue: string
    abstract: string
    keywords: string[]
}
export const outputTypes: { value: OutputType; label: string; en: string }[] = [
    { value: 'paper', label: '学术论文', en: 'PAPER' },
    { value: 'patent', label: '发明专利', en: 'PATENT' },
    { value: 'project', label: '科研项目', en: 'PROJECT' },
    { value: 'award', label: '学术获奖', en: 'AWARD' },
]
export const fields = [
    { code: '0812', name: '计算机科学与技术', en: 'COMPUTER SCIENCE' },
    { code: '0701', name: '数学', en: 'MATHEMATICS' },
    { code: '0805', name: '材料科学与工程', en: 'MATERIALS SCIENCE' },
]
export const scholars: Scholar[] = [
    {
        id: 'S001',
        name: '林知远',
        initials: 'LZY',
        institution: '示例大学 · 计算机学院',
        field: '0812',
        claimed: true,
        bio: '研究多源异构数据中的知识组织、实体关联与信息检索，探索可信、可解释的学术数据基础设施。',
    },
    {
        id: 'S002',
        name: '陈予安',
        initials: 'CYA',
        institution: '示例研究院 · 数据科学中心',
        field: '0812',
        claimed: false,
        bio: '关注知识图谱、开放科学与大规模数据处理。本档案为未认领的虚构样例。',
    },
    {
        id: 'S003',
        name: '周以宁',
        initials: 'ZYN',
        institution: '示例大学 · 数学学院',
        field: '0701',
        claimed: true,
        bio: '研究图上的优化方法、复杂网络与数值计算，关注数学方法在跨学科问题中的应用。',
    },
    {
        id: 'S004',
        name: '沈序',
        initials: 'SX',
        institution: '示例大学 · 材料学院',
        field: '0805',
        claimed: false,
        bio: '面向材料发现中的数据表征与结构分析，开展计算材料学研究。',
    },
]
const research = [
    [
        '多源学术数据的实体关联与可解释消歧',
        'Interpretable Entity Resolution for Scholarly Data',
        '0812',
        'paper',
        2026,
        128,
        ['S001', 'S002'],
    ],
    [
        '面向开放科学的知识图谱增量构建方法',
        'Incremental Knowledge Graphs for Open Science',
        '0812',
        'paper',
        2026,
        86,
        ['S002', 'S001'],
    ],
    [
        '复杂网络上的稀疏优化与结构恢复',
        'Sparse Optimization and Structure Recovery',
        '0701',
        'paper',
        2026,
        54,
        ['S003'],
    ],
    [
        '一种多源数据一致性校验方法及系统',
        'Multi-source Data Consistency Verification',
        '0812',
        'patent',
        2025,
        0,
        ['S001'],
    ],
    [
        '面向新材料发现的结构表示学习',
        'Representation Learning for Materials Discovery',
        '0805',
        'paper',
        2025,
        112,
        ['S004', 'S003'],
    ],
    [
        '开放学术档案的质量评估与持续更新',
        'Quality and Maintenance of Open Research Archives',
        '0812',
        'project',
        2025,
        0,
        ['S002'],
    ],
    [
        '图模型中的鲁棒推断与不确定性量化',
        'Robust Inference in Graph Models',
        '0701',
        'paper',
        2024,
        207,
        ['S003', 'S001'],
    ],
    [
        '高性能复合材料的微观结构分析方法',
        'Microstructure Analysis of Composite Materials',
        '0805',
        'patent',
        2024,
        0,
        ['S004'],
    ],
    [
        '跨领域科研知识组织与检索平台',
        'Cross-disciplinary Research Discovery',
        '0812',
        'award',
        2024,
        0,
        ['S001', 'S002'],
    ],
    [
        '基于图结构的科学文献语义检索',
        'Graph-based Semantic Retrieval of Scientific Literature',
        '0812',
        'paper',
        2023,
        163,
        ['S002', 'S003'],
    ],
    [
        '多尺度材料结构的计算表征与建模',
        'Computational Modeling of Multiscale Materials',
        '0805',
        'project',
        2023,
        0,
        ['S004'],
    ],
    [
        '面向科研协作的网络分析与知识发现',
        'Network Analysis for Research Collaboration',
        '0701',
        'paper',
        2023,
        95,
        ['S003', 'S001'],
    ],
] as const
export const outputs: OutputRecord[] = research.map((item, i) => ({
    id: `DEMO-${String(i + 1).padStart(4, '0')}`,
    title: item[0],
    englishTitle: item[1],
    field: item[2],
    type: item[3],
    year: item[4],
    citations: item[5],
    authors: [...item[6]],
    date: `${item[4]}-${String(11 - (i % 9)).padStart(2, '0')}-01`,
    venue:
        item[3] === 'paper'
            ? '开放科学研究 · 示例期刊'
            : item[3] === 'patent'
              ? '示例专利档案'
              : item[3] === 'project'
                ? '开放研究计划 · 示例项目'
                : '科研创新成果 · 示例奖项',
    abstract: `本样例围绕“${item[0]}”展示成果详情页的信息组织。研究从数据表征、关联分析与结果验证三个方面构建方法框架，讨论不同条件下的适用边界与局限。此摘要及其作者、机构、引用量均为界面演示编写，不对应真实学术出版物。`,
    keywords:
        item[2] === '0812'
            ? ['知识图谱', '实体消歧', '开放科学']
            : item[2] === '0701'
              ? ['复杂网络', '优化方法', '图模型']
              : ['材料计算', '结构表征', '表示学习'],
}))
export const authorNames = (ids: string[]): string =>
    ids.map((id) => scholars.find((s) => s.id === id)?.name ?? '未知作者').join(' · ')
export const fieldName = (code: string): string => fields.find((f) => f.code === code)?.name ?? code
export const typeName = (type: OutputType): string => outputTypes.find((t) => t.value === type)?.label ?? type
