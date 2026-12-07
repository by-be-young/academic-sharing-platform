package com.asp.scholar.application;

import com.asp.scholar.domain.OutputCounts;
import com.asp.scholar.domain.ScholarProfile;
import java.util.List;
import java.util.Optional;

/**
 * 门户只读端口：每个板块独立读取，任一板块抛错只影响该板块。
 * 实现位于 infrastructure，SQL 只读本域前缀表。
 */
public interface ScholarReadPort {

    Optional<ScholarProfile> profile(String scholarId);

    /** 研究领域代码列表；无数据返回空列表。 */
    Dated<List<String>> researchFields(String scholarId);

    /** 四类成果计数；无数据返回全零。 */
    Dated<OutputCounts> outputCounts(String scholarId);
}
