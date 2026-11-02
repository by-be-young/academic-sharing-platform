"""由 B 组需求分析报告 Markdown 生成课程提交 LaTeX；在仓库根执行本脚本。

复用 build-submission-tex.py 的课程模板样式与转换器；不编译 PDF、不生成 Word。
版本历史读取源文档，未知团队信息保留 TODO。图像保留原像素及比例。
"""
from pathlib import Path
import importlib.util,re,os
root=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('submission_tex',root/'scripts/build-submission-tex.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
# 复用通用转换器；封面分工、版本历史以本阶段输入为准，禁止继承旧作业状态。
m.SYMBOLS.update({"◆": r"$\blacklozenge$", "⇢": r"$\dashrightarrow$", "①": "(1)", "②": "(2)"})
original_inline=m.inline
def wrap_inline(text):
    """长类名、方法名与源图哈希允许断行，避免在窄表格内溢出。"""
    rendered=original_inline(text)
    rendered=re.sub(r"(?<![A-Za-z\\])[A-Za-z0-9]{6,}",
                    lambda match: r"\allowbreak{}".join(match[0][i:i+3] for i in range(0,len(match[0]),3)),
                    rendered)
    return re.sub(r"(?<=[A-Za-z0-9])/(?=[A-Za-z0-9])",
                  lambda match: r"/\allowbreak{}",rendered)
m.inline=wrap_inline
original_table=m.render_table
def wrap_table(rows):
    """长内容短表也允许跨页，避免仅按行数判断导致浮动表越过页底。"""
    rendered=original_table(rows)
    columns=len(m.split_row(rows[0]))
    if r"\begin{table}[H]" in rendered and sum(map(len,rows))>1000:
        hsize=re.escape(chr(92)+"hsize")
        weights=[float(x)/columns for x in re.findall(hsize+r"=([0-9.]+)"+hsize,rendered)]
        widths="|".join(r">{\raggedright\arraybackslash}p{%.6f\tablecontentwidth}"%x for x in weights)
        start=rendered.index(r"\hline")
        end=rendered.index(r"\end{tabularx}")
        content=rendered[start:end]
        header_end=content.index(r"\hline",len(r"\hline"))+len(r"\hline")
        head=content[:header_end]
        repeated=(r"\endfirsthead"+"\n"+r"\multicolumn{%d}{r}{（续表）}\\"%columns+"\n"+
                  head+"\n"+r"\endhead"+"\n"+r"\hline\endfoot\hline\endlastfoot"+"\n")
        rendered=(r"\setlength{\tablecontentwidth}{\dimexpr\linewidth-%d\tabcolsep-%d\arrayrulewidth\relax}"%(2*columns,columns+1)+
                  "\n"+r"\begin{longtable}{|"+widths+"|}\n"+head+"\n"+repeated+
                  content[header_end:]+"\n"+r"\end{longtable}")
    header=m.split_row(rows[0])
    fractions=None
    if header[:2]==["序号","业务对象"]:
        fractions=[.07,.17,.35,.20,.21]
    elif header[:2]==["类","职责"]:
        fractions=[.18,.20,.22,.23,.17]
    elif header[:2]==["事项","影响"] and columns==4:
        fractions=[.39,.16,.14,.31]
    elif header[:2]==["编号","发现与影响"]:
        fractions=[.08,.22,.24,.10,.18,.18]
    if fractions:
        values=iter(fractions)
        rendered=re.sub(r"p\{[0-9.]+\\tablecontentwidth\}",
                        lambda match:r"p{%.6f\tablecontentwidth}"%next(values),rendered)
        values=iter(fractions)
        hsize=re.escape(chr(92)+"hsize")
        rendered=re.sub(hsize+r"=[0-9.]+"+hsize,
                        lambda match:r"\hsize=%.6f\hsize"%(next(values)*columns),rendered)
    return rendered.replace(r"\small",r"\normalsize")
m.render_table=wrap_table
jobs=[
('docs/03-需求分析/03-需求分析报告.md','需求分析报告','v0.5')]
roles={'刘凯文':'业务对象清单、追溯表；互评吕海齐','吕海齐':'组长；统筹、报告统稿、对外提交、互评组织；互评刘凯文','刘正阳':'核心业务类图；互评邹恒洲','吴文轩':'数据采集入库时序图；互评王立斌','王立斌':'门户认领审核、检索请求处理时序图；互评吴文轩','邹恒洲':'PPT、AI声明、修改说明；互评刘正阳'}
m.GROUP_NO='TODO:待确认';m.GROUP_NAME='TODO:待确认';m.TEACHER='TODO:待确认'
# 用户提供的需求分析阶段分工；A组互评未提供，不自行指派。
roles.update({'吴昌骏':'组长/总负责人；任务卡与基线、冻结清单、综合稿整合、对外交、业务对象清单主笔、报告统稿',
              '雷俊杰':'核心业务类图（源文件与导出图）、修改说明表',
              '林绍宁':'采集入库、检索请求时序图',
              '张曹远臻':'认领审核时序图、PPT、AI使用声明'})
m.MEMBERS=[(sid,name,roles.get(name,'本阶段工作 TODO:待确认'),'TODO:待确认') for sid,name,role,weight in m.MEMBERS]
# Existing Markdown history is the only source of revision rows; no old assignment history.
for rel,title,version in jobs:
 p=root/rel;s=p.read_text(encoding='utf-8')
 lines=s.splitlines();start=next(i for i,l in enumerate(lines) if l.startswith('## 版本变更历史'));end=next(i for i in range(start+1,len(lines)) if lines[i].startswith('## '))
 hist=[l for l in lines[start+1:end] if l.startswith('|')]
 s='\n'.join(lines[:start]+lines[end:])
 blocks=m.parse_blocks(s.splitlines())
 pre=m.PREAMBLE.replace(r'\vspace{3cm}',r'\vspace{2cm}')
 # Long version histories must span pages rather than overflow a fixed float.
 a=pre.index('% ========== 版本变更历史')
 z=pre.index('% ========== 目录',a)
 pre=pre[:a]+r'\newpage'+'\n'+r'\section*{版本变更历史}'+'\n'+m.render_table(hist)+'\n'+r'\newpage'+'\n'+pre[z:]
 fields={'@@HEADER_RIGHT@@':title,'@@SOURCE@@':rel,'@@DOC_TITLE@@':title+'（已评审）','@@GROUP_NO@@':m.GROUP_NO,'@@GROUP_NAME@@':m.GROUP_NAME,'@@TEACHER@@':m.TEACHER,'@@DATE@@':'2026 年 11 月 2 日','@@VERSION@@':version,'@@MEMBER_ROWS@@':'\n'.join(' & '.join(m.inline(x) for x in row)+(" "+chr(92)*2)+'\n'+r'\hline' for row in m.MEMBERS)}
 for token,value in fields.items():pre=pre.replace(token,value)
 parts=[];buffer=[]
 for kind,payload in blocks:
  image=re.fullmatch(r'!\[([^\]]+)\]\(([^)]+)\)',payload[0]) if kind=='para' and len(payload)==1 else None
  if image:
   parts.append(m.convert_body(buffer));buffer=[]
   # Each original UML raster gets a full page; preserve pixels and source ratio.
   path=image.group(2).replace('./','',1)
   parts.append(r'\clearpage'+'\n'+r'\begin{center}'+'\n'+r'\includegraphics[width=\linewidth,height=0.86\textheight,keepaspectratio]{\detokenize{'+path+'}}\n'+r'\par '+m.inline(image.group(1))+r'\end{center}'+'\n'+r'\clearpage')
  else:buffer.append((kind,payload))
 parts.append(m.convert_body(buffer))
 tex=pre+'\n'+'\n\n'.join(parts)+'\n'+r'\end{document}'+'\n'
 # Explicitly allow breaks in generated long identifiers and hashes.
 tex=tex.replace(r'\usepackage[hidelinks]{hyperref}',r'\usepackage[hidelinks]{hyperref}'+'\n'+r'\usepackage{xurl}'+'\n'+r'\usepackage{amssymb}')
 tex=tex.replace(r'{\small',r'{\normalsize').replace(r'\headheight}{14pt}',r'\headheight}{15pt}')
 # 本次日期同步封面落款，互评说明另页避免段落只剩一两行落在续页。
 tex=tex.replace('二〇二六年十月','二〇二六年十一月')
 tex=tex.replace(r'\section*{当前分工与互评',r'\clearpage'+'\n'+r'\section*{当前分工与互评')
 p.with_suffix('.tex').write_text(tex,encoding='utf-8')
 print('generated',p.with_suffix('.tex').relative_to(root).as_posix())
