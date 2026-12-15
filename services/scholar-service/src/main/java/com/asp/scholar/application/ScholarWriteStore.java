package com.asp.scholar.application;

import com.asp.scholar.domain.ScholarWrite.*;

/** 门户维护持久化端口；实现方须在单事务内完成授权、版本校验、写入与审计。 */
public interface ScholarWriteStore {
    Receipt updatePortal(String scholarId, String accountId, PortalCommand command, String trace);

    Receipt setVisibility(String scholarId, String accountId, VisibilityCommand command, String trace);

    Receipt createOutput(String scholarId, String accountId, OutputCreate command, String trace);

    Receipt updateOutput(String scholarId, String outputId, String accountId, OutputUpdate command, String trace);

    Receipt unlinkOutput(String scholarId, String outputId, String accountId, long version, String trace);
}