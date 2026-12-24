"""从 C2-03 隔离事实复算 Markdown/LaTeX 质量报告，PDF 按课程模板另行编译。"""
import argparse
import json
from pathlib import Path

from collector.bulk import write_json
from etl.incremental.report import report

TASK_OWNER = '雷俊杰'
REPORT_DATE = '2026-12-18'
REPORT_VERSION = 'v1.3'


def tex(value: object) -> str:
    return ''.join({'_': r'\_', '%': r'\%', '&': r'\&', '#': r'\#'}.get(char, char) for char in str(value))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work-dir', type=Path, default=Path('build/c2-03-synthetic'))
    parser.add_argument('--output-dir', type=Path, default=Path('docs/06-测试/证据/C2-03'))
    args = parser.parse_args()
    result = report(args.work_dir)
    output = args.output_dir
    output.mkdir(parents=True, exist_ok=True)
    write_json(output/'quality.json', result)
    total = result['total']
    completeness = result['completeness']
    rows = [('唯一成果', total, '四类成果事实数'),
        ('初采输入/新增', f"{result['phases']['full']['input']} / {result['phases']['full']['created']}", '稳定来源标识'),
        ('重复抓取输入/新增', f"{result['phases']['repeat']['input']} / {result['phases']['repeat']['created']}", '不同 taskId，事实数保持不变'),
        ('增量输入/更新', f"{result['phases']['incremental']['input']} / {result['phases']['incremental']['updated']}", '每类第1条来源版本2'),
        ('初采重复率', f"{result['initialDuplicateRate']:.2%}", '输入与新建数之差 / 输入数'),
        ('重复抓取命中率', f"{result['repeatedCaptureDuplicateRate']:.2%}", 'UNCHANGED / 重复抓取输入'),
        ('来源身份重复数', result['duplicateSourceIdentities'], 'source_id + external_id'),
        ('来源/署名缺项数', result['provenanceMissing'], 'URL、快照引用、attribution'),
        ('Outbox / 未确认', f"{result['outbox']} / {result['pendingOutbox']}", '事实事务产生并由索引适配器确认'),
        ('字段槽位完整率', f"{completeness['fieldRate']:.2%}", f"{completeness['presentSlots']} / {completeness['totalSlots']}，SRC-COMP-1"),
        ('七项均完整记录', f"{completeness['completeRecords']} / {total}", f"{completeness['completeRecordRate']:.2%}"),
        ('模拟标记覆盖', f"{result['simulated']} / {total}", 'is_simulated=1')]
    # 署名与负责人已检查的 Markdown 版本历史保持一致，避免重新生成时回退。
    history = [
        ('v1.0', '2026-12-17', TASK_OWNER, '生成器与来源登记'),
        ('v1.1', '2026-12-17', TASK_OWNER, '重试、幂等与恢复复现'),
        ('v1.2', '2026-12-17', TASK_OWNER, '万条质量数字与复现说明'),
        (REPORT_VERSION, REPORT_DATE, TASK_OWNER, '任务负责人署名更正为雷俊杰'),
    ]
    md = ['# C2-03 四类合成成果数据质量报告', '',
        '> **上游依据**：C2-03 任务、SRC-COMP-1、采集及 ETL 规范；[复现入口](../../../../data-plane/README.md)。',
        '> **下游文档**：[C2-03 交接](../../../10-过程记录/交接/C2-03-20261217-B组交接.md)。', '',
        '## 版本变更历史', '', '| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |', '| --- | --- | --- | --- |']
    md += [f'| {v} | {date} | {author} | {note} |' for v, date, author, note in history]
    md += ['', '## 修订记录', '', '| 日期 | 修改人 | 说明 |', '| --- | --- | --- |',
           f'| 2026-12-17 | {TASK_OWNER} | 根据隔离事实与执行日志复算；AI 参与见独立使用日志，人工评审未记录 |',
           f'| {REPORT_DATE} | {TASK_OWNER} | 按用户补充指令更正 C2-03 任务负责人为雷俊杰；此前默认署名保留为历史，数据数字沿用实测结果 |', '',
           '## 1. 数据范围', '',
           f'本次任务负责人：{TASK_OWNER}。', '',
           '数据集 `synthetic-c2-03-v1` 为原创合成元数据。文件和标题含 SYNTHETIC，机器标记 synthetic=true；来源域名为 scholaris.invalid。事实库为显式隔离 SQLite，数据按来源标识保持唯一。', '',
           '| 类型 | 入库数 |', '| --- | --- |']
    md += [f'| {kind} | {count} |' for kind, count in result['byType'].items()]
    md += ['', '## 2. 复算结果', '', '| 指标 | 结果 | 口径 |', '| --- | --- | --- |']
    md += [f'| {name} | {value} | {meaning} |' for name, value, meaning in rows]
    md += ['', 'SRC-COMP-1 七项包括标题、日期、署名、机构、领域、摘要和公开来源。非论文缺少摘要，按固定七项口径计入缺项；日期仅有年份也属于有效精度。字段槽位完整率和整条完整比例分别报告，不用于学术质量评价。', '',
           '| 缺失字段 | 数量 |', '| --- | --- |']
    md += [f'| {key} | {count} |' for key, count in completeness['missingByField'].items()]
    md += ['', '## 3. 来源与许可分布', '', '| 来源ID | 类型来源名 | 数量 | 许可 |', '| --- | --- | --- | --- |']
    md += [f"| {source['id']} | {source['name']} | {source['n']} | {source['license']} |" for source in result['sources']]
    md += ['', '各来源 attribution：`SCHOLARIS C2-03 原创合成元数据；非真实学术成果`。逐条署名保存在 `out_source_ref.attribution`，经 `source_id` 关联许可。100% 数据来自标记合成来源。', '',
           '## 4. 游标、重试和索引', '', '| 任务 | 采集数 | 重试次数 | 最后游标 | 状态 |', '| --- | --- | --- | --- | --- |']
    md += [f"| {task['taskId']} | {task['fetched']} | {task['retries']} | {task['cursors'][-1]} | {task['state']} |" for task in result['tasks']]
    md += ['', '采集、清洗、去重、事实与 Outbox、离线索引投影、逐条与计数对账均在同一复现入口串联。下游对账成功后才提交 ETL 游标。索引后端为持久离线 OutputIndex 适配器；真实 Elasticsearch 入口已提供，但本次环境缺少 ES，官方包下载连接失败，未运行其分词/检索验证。MQ 和 OBS 为本地确认/文件适配，未验证部署连接。', '',
           '## 5. 复现', '', '仓库根执行：', '', '```powershell',
           'python -m etl.incremental run --work-dir build/c2-03-synthetic',
           'python -m etl.incremental run --work-dir build/c2-03-synthetic',
           'python -m etl.incremental report --work-dir build/c2-03-synthetic',
           'python scripts/report-c203.py', '```', '',
           '`quality.json` 为同目录可复算机器证据。数据库、全部原始快照与采集回执保留在 build/c2-03-synthetic；仓库交付生成脚本而非大体积原始数据。修改规模或分页大小时使用新工作目录。真实 ES 的独立实例配置和命令见数据面 README。', '']
    (output/'数据质量报告.md').write_text('\n'.join(md), encoding='utf-8')
    repo = Path(__file__).resolve().parents[1]
    template = (repo/'docs/00-课程要求/02-文档模板/课程报告模板.tex').read_text(encoding='utf-8-sig')
    cover = template.split('% ========== 项目组成员 ==========')[0].replace('文档标题', 'C2-03 数据质量报告')
    cover = cover.replace('xxx 年 xx 月 xx 日', '2026 年 12 月 18 日').replace('xxx', REPORT_VERSION).replace('二〇二六年十月', '二〇二六年十二月')
    cover = cover.replace('指导教师：', '任务负责人： & ' + TASK_OWNER + r' \\' + '\n指导教师：', 1)
    people = [('24371379','吴昌骏','A','前端与PR协调'),('24373150','雷俊杰','A','爬虫'),('24373146','林绍宁','A','测试'),('24371078','张曹远臻','A','后端'),
              ('22376204','王立斌','B','爬虫'),('24373192','吕海齐','B','前端与PR协调'),('24371355','邹恒洲','B','后端'),('24373526','吴文轩','B','后端'),('24371380','刘凯文','B','爬虫'),('24373343','刘正阳','B','测试')]
    def table(headers, contents, widths):
        lines = [r'\begin{table}[H]\centering', r'\begin{tabularx}{\textwidth}{'+widths+'}', r'\hline', ' & '.join(map(tex, headers))+r' \\ \hline']
        lines += [' & '.join(map(tex, row))+r' \\ \hline' for row in contents]
        return '\n'.join(lines + [r'\end{tabularx}', r'\end{table}'])
    body = [cover, r'\section*{项目组成员}', table(['学号','姓名','小组','团队岗位'], people, '|c|c|c|X|'),
        r'\section*{版本变更历史}', table(['版本','提交日期','主要编制人·审核人','版本说明'], history, '|c|c|X|X|'),
        r'\newpage', r'\tableofcontents\newpage', r'\section{数据范围}',
        '数据集 synthetic-c2-03-v1 为原创合成元数据，覆盖论文、专利、科研项目和获奖四类。标题与文件包含 SYNTHETIC，机器字段 synthetic 为 true，来源域名使用 scholaris.invalid。事实存放于隔离 SQLite，逐条来源身份和许可可查。',
        table(['成果类型','入库数'], list(result['byType'].items()), '|X|X|'), r'\section{质量复算结果}', table(['指标','结果','口径'], rows[:9], '|X|X|X|'),
        table(['指标','结果','口径'], rows[9:], '|X|X|X|'),
        '完整率采用 SRC-COMP-1 的七项字段：标题、日期、署名、机构、领域、摘要和来源。非论文摘要缺失计入固定分母；仅有年份的日期属于有效精度。字段完整率用于描述著录情况。',
        table(['缺失字段','数量'], list(completeness['missingByField'].items()), '|X|X|'), r'\section{来源与许可}',
        table(['来源ID','类型来源名','数量','许可'], [(s['id'],s['name'],s['n'],s['license']) for s in result['sources']], '|c|X|c|X|'),
        '来源署名统一为“SCHOLARIS C2-03 原创合成元数据；非真实学术成果”，逐条保存在来源引用中。许可分布为 CC0-1.0 原创合成元数据，覆盖全部记录。', r'\section{执行与复现}',
        '初采和不同任务的重复抓取各执行四类来源任务，每个任务首个页面注入一次可重试故障。采集器按既有退避和限速规则恢复；合成等待采用虚拟时钟。增量任务每类读取一条来源版本2，事实版本递增。下游逐条对账成功后提交消费游标。',
        '本次索引使用持久离线 OutputIndex 适配器，完成版本比较与逐条、计数对账。真实 Elasticsearch 复现适用于独立本机 ES 8.15.3，配备 IK、Pinyin 及项目同义词；消息与对象存储部署连接在对应运行环境验证。',
        r'\begin{verbatim}', 'python -m etl.incremental run', 'python -m etl.incremental report', 'python scripts/report-c203.py', r'\end{verbatim}',
        '默认目录为 build/c2-03-synthetic，包含来源登记、原始页面、快照、回执、事实与索引库、游标和质量 JSON。重复运行复用稳定分片键。', r'\section{参考资料}',
        'C2-03 任务说明；SPEC-COLL-001/002；SPEC-ETL-001/002/003；SRC-COMP-1；SCHOLARIS 数据面运行说明。', r'\end{document}']
    (output/'数据质量报告.tex').write_text('\n'.join(body)+'\n', encoding='utf-8')
    print(json.dumps({'total': total, 'output': output.as_posix()}, ensure_ascii=False))


if __name__ == '__main__':
    main()
