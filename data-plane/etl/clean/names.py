"""作者姓名展示顺序规整。

OpenAlex 与部分 Crossref 记录把中文作者姓名按“名 姓”顺序返回（如“一飞 刘”），
中文习惯与站内其他姓名均为“姓 名”，入库前统一纠正；仅处理可判定的中文姓名，
日文等无法判定的姓名保持原样。
"""
import re

_CJK = r"\u3400-\u4dbf\u4e00-\u9fff"

# 常见单姓与复姓，仅用于判定中文姓名中哪一段是姓氏，不穷举生僻姓氏。
_SINGLE_SURNAMES = set(
    "赵钱孙李周吴郑王冯陈褚卫蒋沈韩杨朱秦尤许何吕施张孔曹严华金魏陶姜戚谢邹喻柏水窦章"
    "云苏潘葛奚范彭郎鲁韦昌马苗凤花方俞任袁柳酆鲍史唐费廉岑薛雷贺倪汤滕殷罗毕郝邬安"
    "常乐于时傅皮卞齐康伍余元卜顾孟平黄和穆萧尹姚邵湛汪祁毛禹狄米贝明臧计伏成戴谈宋"
    "茅庞熊纪舒屈项祝董梁杜阮蓝闵席季麻强贾路娄危江童颜郭梅盛林刁钟徐邱骆高夏蔡田樊"
    "胡凌霍虞万支柯昝管卢莫经房裘缪干解应宗丁宣贲邓郁单杭洪包诸左石崔吉钮龚程嵇邢滑"
    "裴陆荣翁荀羊於惠甄曲家封芮羿储靳汲邴糜松井段富巫乌焦巴弓牧隗山谷车侯宓蓬全郗班"
    "仰秋仲伊宫宁仇栾暴甘钭厉戎祖武符刘景詹束龙叶幸司韶郜黎蓟薄印宿白怀蒲邰从鄂索咸"
    "籍赖卓蔺屠蒙池乔阴胥能苍双闻莘党翟谭贡劳逄姬申扶堵冉宰郦雍却璩桑桂濮牛寿通边扈"
    "燕冀郏浦尚农温别庄晏柴瞿阎充慕连茹习宦艾鱼容向古易慎戈廖庾终暨居衡步都耿满弘匡"
    "国文寇广禄阙欧殳沃利蔚越夔隆师巩厍聂晁勾敖融冷訾辛阚那简饶空曾毋沙乜养鞠须丰巢"
    "关蒯相查后荆红游竺权逯盖益桓公"
)
_COMPOUND_SURNAMES = {
    "欧阳", "太史", "端木", "上官", "司马", "东方", "独孤", "南宫", "万俟", "闻人", "夏侯",
    "诸葛", "尉迟", "公羊", "赫连", "澹台", "皇甫", "宗政", "濮阳", "公冶", "太叔", "申屠",
    "公孙", "慕容", "仲孙", "钟离", "长孙", "宇文", "司徒", "鲜于", "司空", "闾丘", "子车",
    "亓官", "司寇", "巫马", "公西", "颛孙", "壤驷", "公良", "漆雕", "乐正", "宰父", "谷梁",
    "拓跋", "夹谷", "轩辕", "令狐", "段干", "百里", "呼延", "东郭", "南门", "羊舌", "微生",
    "公户", "公玉", "公仪", "梁丘", "公仲", "公上", "公门", "公山", "公坚", "左丘", "公伯",
    "西门", "公祖", "第五", "公乘", "贯丘", "公皙", "南荣", "东里", "东宫", "仲长", "子书",
    "子桑", "即墨", "达奚", "褚师",
}


def _is_surname(token: str) -> bool:
    return (len(token) == 1 and token in _SINGLE_SURNAMES) or token in _COMPOUND_SURNAMES


def normalize_author_display(name: str) -> str:
    """把可判定的中文倒序姓名改为“姓名”顺序，其余姓名原样返回。"""
    value = " ".join(str(name or "").split())
    if not re.search(f"[{_CJK}]", value):
        return value

    parts = value.split(" ")
    cjk_parts = [p for p in parts if re.fullmatch(f"[{_CJK}]+", p)]
    latin_parts = [p for p in parts if re.fullmatch(r"[A-Za-z][A-Za-z.'-]*", p)]

    if len(parts) == 2 and len(cjk_parts) == 2:
        first, second = cjk_parts
        if _is_surname(second) and not _is_surname(first):
            return second + first
        if _is_surname(first) and not _is_surname(second):
            return first + second
        if _is_surname(second) and _is_surname(first):
            # 两段都像姓氏时按公开源“名 姓”惯例，以第二段为姓。
            return second + first
        return value

    if len(parts) == 4 and len(cjk_parts) == 2 and len(latin_parts) == 2:
        first_cjk, second_cjk = cjk_parts
        if _is_surname(first_cjk) and not _is_surname(second_cjk):
            return first_cjk + second_cjk
        if _is_surname(second_cjk) and not _is_surname(first_cjk):
            return second_cjk + first_cjk
        if _is_surname(second_cjk):
            return second_cjk + first_cjk
        return value

    return value