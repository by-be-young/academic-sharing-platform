package com.asp.output.application;

import com.asp.output.domain.OutputDetail;
import com.asp.output.domain.OutputSnapshot;
import java.util.List;
import java.util.Optional;

/** 成果只读端口：一次加载详情所需事实，相关成果按公开标题与关键词检索。 */
public interface OutputReadPort {

    Optional<OutputSnapshot> load(long outputId);

    /** 返回最多 limit 条可公开的相关成果，必须排除自身，且不返回非公开成果。 */
    List<OutputDetail.Summary> related(OutputSnapshot source, int limit);
}
