package com.dev.lib.jpa.dialect;

import org.hibernate.boot.model.FunctionContributions;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.dialect.function.CommonFunctionFactory;
import org.hibernate.type.SqlTypes;

public class KingbaseDialect extends PostgreSQLDialect {

    @Override
    protected String columnType(int sqlTypeCode) {
        return switch (sqlTypeCode) {
            case SqlTypes.BOOLEAN -> "bool";
            case SqlTypes.BIT -> "bit";
            case SqlTypes.BLOB -> "blob";
            case SqlTypes.CLOB -> "clob";
            case SqlTypes.NCLOB -> "nclob";
            default -> super.columnType(sqlTypeCode);
        };
    }

    @Override
    public String getSelectGUIDString() {
        return "select sys_guid_name()";
    }

    @Override
    public void initializeFunctionRegistry(FunctionContributions contributions) {
        super.initializeFunctionRegistry(contributions);
        var functions = new CommonFunctionFactory(contributions);
        functions.cosh();
        functions.sinh();
        functions.tanh();
        functions.soundex();
        functions.instr();
        functions.substr();
        functions.bitand();
        functions.lastDay();
        functions.addMonths();
        functions.monthsBetween();
    }
}
