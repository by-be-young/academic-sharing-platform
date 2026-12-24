package com.asp.scholar;

import java.sql.Connection;
import java.sql.SQLException;
import org.h2.api.Trigger;

/** 在事务的指定落表阶段制造数据库故障，验证事实、审计和回执一起回滚。 */
public final class FailingWriteTrigger implements Trigger {
    @Override
    public void fire(Connection connection, Object[] oldRow, Object[] newRow) throws SQLException {
        throw new SQLException("C2-05 injected storage failure", "45000");
    }
}
