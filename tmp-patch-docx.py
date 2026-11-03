from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import tempfile

root = Path(__file__).resolve().parent
src = root / 'docs/03-需求分析/提交材料/01-需求分析报告-格物志.docx'
media = {
    'word/media/image1.png': root/'docs/03-需求分析/figures/业务类图.png',
    'word/media/image2.png': root/'docs/03-需求分析/figures/数据采集入库时序图2.png',
    'word/media/image3.png': root/'docs/03-需求分析/figures/门户认领审核时序图2.png',
    'word/media/image4.png': root/'docs/03-需求分析/figures/检索请求处理时序图2.png',
}
repl = {
    '用户本次会话复核结论为通过': '现有综合内容复核记录为通过',
    '用户 2026-10-29 确认': '2026-10-29 决策记录',
    '用户本次会话': '既有复核记录',
    '用户本次': '本轮原始记录',
    '用户确认': '决策记录',
    '按用户': '按既有记录',
    '追加草稿条目': '追加未生效版本条目',
    'v1.1': 'v1.5',
    '2890 × 2006': '9394 × 9282',
    '数据采集入库时序图.png': '数据采集入库时序图2.png',
    '门户认领审核时序图.png': '门户认领审核时序图2.png',
    '检索请求处理时序图.png': '检索请求处理时序图2.png',
}
tmp = src.with_suffix('.patched.docx')
with ZipFile(src) as zin, ZipFile(tmp, 'w', ZIP_DEFLATED) as zout:
    for info in zin.infolist():
        data = zin.read(info.filename)
        if info.filename in media:
            data = media[info.filename].read_bytes()
        elif info.filename.endswith('.xml') or info.filename.endswith('.rels'):
            text = data.decode('utf-8')
            for a,b in repl.items(): text=text.replace(a,b)
            data=text.encode('utf-8')
        zout.writestr(info, data)
tmp.replace(src)

# Patch the two companion Word files' visible text to the same neutral wording.
for src in [root/'docs/03-需求分析/提交材料/07-修改说明与版本记录表-格物志.docx', root/'docs/03-需求分析/提交材料/08-AI使用声明-格物志.docx']:
    tmp=src.with_suffix('.patched.docx')
    with ZipFile(src) as zin, ZipFile(tmp,'w',ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            data=zin.read(info.filename)
            if info.filename.endswith('.xml') or info.filename.endswith('.rels'):
                text=data.decode('utf-8')
                for a,b in repl.items(): text=text.replace(a,b)
                data=text.encode('utf-8')
            zout.writestr(info,data)
    tmp.replace(src)
