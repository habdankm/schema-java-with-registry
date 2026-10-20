package com.stano.schema.gensql.impl.postgresql;

import com.stano.schema.gensql.impl.common.ColumnTypeMapper;
import com.stano.schema.model.BooleanMode;
import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnType;
import com.stano.schema.model.Schema;

public class PostgreSQLColumnTypeMapper extends ColumnTypeMapper {
  public PostgreSQLColumnTypeMapper(BooleanMode booleanMode, Schema schema) {
    super(booleanMode, schema);
  }

  @Override
  protected String getSequenceSql() {
    return "serial";
  }

  @Override
  protected String getLongSequenceSql() {
    return "bigserial";
  }

  @Override
  protected String getByteSql() {
    return "smallint";
  }

  @Override
  protected String getNativeBooleanSql() {
    return "boolean";
  }

  /**
   * THE DECLARED TYPE SURVIVES THE ROUND TRIP (owner, 21 X 2026): a type A read from a database must appear as A in the schema XML and as A in the
   * database after a restore. This method answered {@code text} for EVERY varchar, so a declaration saying {@code varchar(100)} built an unlimited column
   * on PostgreSQL - the declared limit was silently dropped, and the tool disagreed with its own reader, which reports {@code varchar(100)} for the same
   * column (measured on one table, both directions).
   *
   * <p>PostgreSQL does treat varchar(n) and text as one type with different length checks and no performance difference - which is exactly why keeping
   * the limit costs nothing and is the only honest answer: the declaration asked for a limit and gets it. An ABSENT length still becomes {@code text},
   * because that is what "no limit" means here.
   */
  @Override
  protected String getVarcharSql(Column column) {
    return column.getLength() > 0 ? "varchar(" + column.getLength() + ")" : "text";
  }

  @Override
  protected String getTextSql(Column column) {
    if (schema != null && !schema.isCaseSensitiveText()) {
      return "citext";
    }
    return "text";
  }

  @Override
  protected String getCitextSql() {
    return "citext";
  }

  @Override
  protected String getCstextSql() {
    return "text";
  }

  @Override
  protected String getBinarySql() {
    return "bytea";
  }

  @Override
  protected String getJsonSql() {
    return "jsonb";
  }

  @Override
  protected String getUUIDSql(Column column) {
    return "uuid";
  }

  @Override
  protected String getTimestampTZSql() {
    return "timestamptz";
  }

  @Override
  protected String getArraySql(Column column) {
    ColumnType elementType = column.getElementType();
    return switch (elementType) {
      case ColumnType.VARCHAR -> getVarcharSql(column) + "[]";
      case ColumnType.CHAR -> getCharSql(column) + "[]";
      case ColumnType.TEXT -> getTextSql(column) + "[]";
      case ColumnType.DECIMAL -> getDecimalSql(column) + "[]";
      case ColumnType.BYTE -> getByteSql() + "[]";
      case ColumnType.SHORT -> getShortSql() + "[]";
      case ColumnType.INT -> getIntSql() + "[]";
      case ColumnType.LONG -> getLongSql() + "[]";
      default ->
          throw new IllegalArgumentException("Unsupported array element type: " + elementType);
    };
  }

  @Override
  protected String getEnumSql(Column column) {
    if (schema == null) {
      return "varchar(255)";
    }
    String name = schema.getEnumType(column.getEnumType()).getName();
    return name.replaceAll("(?<=[a-z0-9])([A-Z])", "_$1").toLowerCase();
  }
}
