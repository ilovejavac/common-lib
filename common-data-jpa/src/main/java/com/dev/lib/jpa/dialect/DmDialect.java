package com.dev.lib.jpa.dialect;

import org.hibernate.boot.model.FunctionContributions;
import org.hibernate.boot.model.TypeContributions;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.function.CommonFunctionFactory;
import org.hibernate.dialect.identity.IdentityColumnSupport;
import org.hibernate.dialect.identity.IdentityColumnSupportImpl;
import org.hibernate.dialect.pagination.LimitHandler;
import org.hibernate.dialect.pagination.LimitOffsetLimitHandler;
import org.hibernate.dialect.sequence.NextvalSequenceSupport;
import org.hibernate.dialect.sequence.SequenceSupport;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.descriptor.jdbc.JsonAsStringJdbcType;
import org.hibernate.type.descriptor.sql.internal.DdlTypeImpl;

public class DmDialect extends Dialect {

    public DmDialect() {
        super(DatabaseVersion.make(8));
        registerKeyword("last");
        registerKeyword("size");
    }

    @Override
    protected String columnType(int sqlTypeCode) {
        return switch (sqlTypeCode) {
            case SqlTypes.BOOLEAN, SqlTypes.BIT -> "bit";
            case SqlTypes.DOUBLE -> "double";
            case SqlTypes.FLOAT -> "float";
            case SqlTypes.TIMESTAMP -> "datetime($p)";
            case SqlTypes.NCHAR -> "char($l)";
            case SqlTypes.NVARCHAR -> "varchar($l)";
            case SqlTypes.LONG32VARCHAR, SqlTypes.LONG32NVARCHAR -> "text";
            case SqlTypes.LONG32VARBINARY -> "image";
            case SqlTypes.NCLOB, SqlTypes.JSON -> "clob";
            default -> super.columnType(sqlTypeCode);
        };
    }

    @Override
    protected void registerColumnTypes(TypeContributions contributions, ServiceRegistry registry) {
        super.registerColumnTypes(contributions, registry);
        contributions.getTypeConfiguration().getDdlTypeRegistry()
                .addDescriptor(new DdlTypeImpl(SqlTypes.JSON, "clob", this));
    }

    @Override
    public void contributeTypes(TypeContributions contributions, ServiceRegistry registry) {
        super.contributeTypes(contributions, registry);
        contributions.contributeJdbcType(JsonAsStringJdbcType.INSTANCE);
    }

    @Override
    public int getMaxVarcharLength() {
        return 32767;
    }

    @Override
    public int getPreferredSqlTypeCodeForBoolean() {
        return SqlTypes.BIT;
    }

    @Override
    public void initializeFunctionRegistry(FunctionContributions contributions) {
        super.initializeFunctionRegistry(contributions);
        var functions = new CommonFunctionFactory(contributions);
        functions.cosh();
        functions.sinh();
        functions.tanh();
        functions.trunc();
        functions.log();
        functions.log10();
        functions.soundex();
        functions.instr();
        functions.substr();
        functions.initcap();
        functions.translate();
        functions.bitand();
        functions.lastDay();
        functions.toCharNumberDateTimestamp();
        functions.addMonths();
        functions.monthsBetween();
        functions.stddev();
        functions.variance();
        functions.concat_pipeOperator();
    }

    @Override
    public LimitHandler getLimitHandler() {
        return LimitOffsetLimitHandler.INSTANCE;
    }

    @Override
    public IdentityColumnSupport getIdentityColumnSupport() {
        return new IdentityColumnSupportImpl() {
            @Override
            public boolean supportsIdentityColumns() {
                return true;
            }

            @Override
            public String getIdentityColumnString(int type) {
                return "identity";
            }

            @Override
            public String getIdentitySelectString(String table, String column, int type) {
                return "select SCOPE_IDENTITY()";
            }
        };
    }

    @Override
    public SequenceSupport getSequenceSupport() {
        return new NextvalSequenceSupport() {
            @Override
            public String getSequenceNextValString(String sequenceName) {
                return "select " + getSelectSequenceNextValString(sequenceName);
            }
        };
    }

    @Override
    public String getQuerySequencesString() {
        return """
                select sequences.sequence_name, sequences.sequence_owner as sequence_schema,
                       '' as sequence_catalog, objects.info3 as start_value,
                       sequences.min_value as minimum_value, sequences.max_value as maximum_value,
                       sequences.increment_by as increment
                from all_sequences sequences
                left join sys.sysobjects schemas on schemas.type$ = 'SCH'
                     and schemas.name = sequences.sequence_owner
                left join sys.sysobjects objects on objects.subtype$ = 'SEQ'
                     and objects.schid = schemas.id and objects.name = sequences.sequence_name
                """;
    }

    @Override
    public String getSelectGUIDString() {
        return "select GUID()";
    }

    @Override
    public boolean supportsCurrentTimestampSelection() {
        return true;
    }

    @Override
    public String getCurrentTimestampSelectString() {
        return "select current_timestamp()";
    }

    @Override
    public String getAddColumnString() {
        return "add";
    }

    @Override
    public String getCascadeConstraintsString() {
        return " cascade";
    }
}
