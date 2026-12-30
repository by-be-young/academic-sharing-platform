"""汇总 Nginx 检索耗时。输入为完成时间、状态、上游秒数、分面标志四列。"""
from collections import Counter
import json
import math
import sys
from typing import Iterable


def summarize(lines: Iterable[str], start: int, end: int) -> dict:
    times = {"search": [], "facet": []}
    statuses = {name: Counter() for name in times}
    for line in lines:
        if not line.endswith("\n"):
            continue  # docker logs 跟随输出的最后一行可能尚未写完
        timestamp, status, elapsed, facet = line.split()
        if not start <= round(float(timestamp)*1000) < end:
            continue
        name = {"0": "search", "1": "facet"}[facet]
        statuses[name][status] += 1
        if status in ("200", "304"):
            times[name].append(round(float(elapsed)*1000))
    result = {}
    for name, values in times.items():
        values.sort()
        if not values:
            raise ValueError(name + " 缺少成功样本")
        stats = {f"p{q}": values[math.ceil(q*len(values)/100)-1] for q in (50, 95, 99)}
        result[name] = dict(n=len(values), status=statuses[name], **stats)
    return dict(startMs=start, endMs=end, gatewayMs=result)


if __name__ == "__main__":
    print(json.dumps(summarize(sys.stdin, int(sys.argv[1]), int(sys.argv[2])), indent=2))
