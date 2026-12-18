"""采集抓取失败类型：统一区分可重试与永久错误，供执行引擎写审计日志。"""


class FetchFailure(RuntimeError):
    """抓取失败基类；code 为失败原因码，retryable 决定是否进入退避重试。"""

    def __init__(self, code: str, retryable: bool, detail: str | None = None):
        super().__init__(f"{code}: {detail}" if detail else code)
        self.code = code
        self.retryable = retryable
        self.detail = detail
