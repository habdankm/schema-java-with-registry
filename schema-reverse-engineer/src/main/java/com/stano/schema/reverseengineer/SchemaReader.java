package com.stano.schema.reverseengineer;

import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnPair;
import com.stano.schema.model.ColumnType;
import com.stano.schema.model.Key;
import com.stano.schema.model.KeyColumn;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.Relation;
import com.stano.schema.model.RelationType;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import com.stano.schema.reverseengineer.impl.common.DialectFactory;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import org.apache.commons.text.StringEscapeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SchemaReader {
  private static final Logger LOGGER = LoggerFactory.getLogger(SchemaReader.class);

  /**
   * The FALLBACK schema, used only when the CONNECTION reports none of its own. It is not "the"
   * default: H2 keeps PUBLIC and PostgreSQL keeps public, so the default is asked of the connection
   * and this constant answers only a driver that says nothing.
   */
  public static final String DEFAULT_SCHEMA = "public";

  /**
   * Reads the given database's metadata into a {@link Schema}, introspecting only the {@code
   * public} schema. Equivalent to {@link #readSchema(Connection, String)} with {@link
   * #DEFAULT_SCHEMA}.
   */
  public Schema readSchema(Connection connection) {
    return readSchema(connection, DEFAULT_SCHEMA);
  }

  /**
   * Reads the given database's metadata into a {@link Schema}, choosing which schema to introspect
   * by the flag rather than by a name assumed for every engine.
   *
   * <p>Off, the default is {@link #DEFAULT_SCHEMA}, exactly as above. On, the schema is what the
   * ENGINE says its default is - PUBLIC on H2, public on PostgreSQL, dbo on SQL Server - which is a
   * fact about that database and not a constant: assuming one name for every engine made this
   * introspect nothing at all on the other one.
   */
  public Schema readSchema(Connection connection, boolean withEngineAwareSchemaName) {
    if (!withEngineAwareSchemaName) {
      return readSchema(connection, DEFAULT_SCHEMA);
    }

    try {
      return readSchema(connection, new DialectFactory().resolve(connection).defaultSchema());
    } catch (SQLException x) {
      throw new RuntimeException(x);
    }
  }

  /**
   * Reads the given database's metadata into a {@link Schema}, introspecting only the named schema
   * (rather than every schema visible on the connection).
   *
   * @param connection the JDBC connection to introspect
   * @param dbSchema the name of the database schema to introspect (e.g. {@code "public"})
   * @return the resulting in-memory schema model, with every table's {@code schemaName} set to
   *     {@code dbSchema}
   */
  public Schema readSchema(Connection connection, String dbSchema) {
    try {
      var schema = new Schema(null);
      var metaData = connection.getMetaData();

      populateTables(schema, metaData, dbSchema);
      populateColumns(schema, metaData, dbSchema);
      populatePrimaryKeys(schema, metaData, dbSchema);
      // The one engine-specific step goes through the dialect the driver names.
      new DialectFactory().resolve(connection).populateConstraints(schema, connection, dbSchema);
      populateKeys(schema, metaData, dbSchema);
      populateImportedKeys(schema, metaData, dbSchema);

      return schema;
    } catch (SQLException x) {
      throw new RuntimeException(x);
    }
  }

  private void populateTables(Schema schema, DatabaseMetaData metaData, String dbSchema)
      throws SQLException {
    try (var resultSet = metaData.getTables(null, dbSchema, null, new String[] {"TABLE"})) {
      while (resultSet.next()) {
        String tableName = resultSet.getString("TABLE_NAME");
        schema.addTable(new Table(schema, dbSchema, tableName, null, null, false));
      }
    }
  }

  private void populateColumns(Schema schema, DatabaseMetaData metaData, String dbSchema)
      throws SQLException {
    try (var resultSet = metaData.getColumns(null, dbSchema, null, null)) {
      while (resultSet.next()) {
        String tableName = resultSet.getString("TABLE_NAME");
        String columnName = resultSet.getString("COLUMN_NAME");
        int dataType = resultSet.getInt("DATA_TYPE");
        String typeName = resultSet.getString("TYPE_NAME");
        String columnDef = resultSet.getString("COLUMN_DEF");
        int columnSize = resultSet.getInt("COLUMN_SIZE");
        int decimalDigits = resultSet.getInt("DECIMAL_DIGITS");
        String nullable = resultSet.getString("IS_NULLABLE");
        String autoIncrement = resultSet.getString("IS_AUTOINCREMENT");
        String generatedColumn = resultSet.getString("IS_GENERATEDCOLUMN");

        schema
            .getOptionalTable(tableName)
            .ifPresent(
                table -> {
                  ColumnType columnType =
                      getColumnType(dataType, typeName, autoIncrement.equals("YES"), columnSize);

                  table
                      .getColumns()
                      .add(
                          new Column(
                              columnName,
                              columnType,
                              getColumnSize(columnType, columnSize),
                              getDecimalDigits(columnType, decimalDigits),
                              nullable.equals("NO"),
                              null,
                              generatedColumn.equals("YES") ? null : columnDef,
                              generatedColumn.equals("YES")
                                  ? "generated always as " + columnDef + " stored"
                                  : null,
                              null,
                              null,
                              null,
                              getElementType(dataType, typeName, columnSize)));
                });
      }
    }
  }

  private void populatePrimaryKeys(Schema schema, DatabaseMetaData metaData, String dbSchema)
      throws SQLException {
    var primaryKeyData = new HashMap<String, List<PrimaryKeyData>>();

    // One call per table, WITH its name: getTables takes a name PATTERN, where null means
    // no filter, but getPrimaryKeys takes a table NAME and a null is not a filter for it.
    try (var tableRows = metaData.getTables(null, dbSchema, null, new String[] {"TABLE"})) {
      while (tableRows.next()) {
        String perTableName = tableRows.getString("TABLE_NAME");
        try (var resultSet = metaData.getPrimaryKeys(null, dbSchema, perTableName)) {
          while (resultSet.next()) {
            String tableName = resultSet.getString("TABLE_NAME");
            String columnName = resultSet.getString("COLUMN_NAME");
            int keySequence = resultSet.getInt("KEY_SEQ");

            primaryKeyData.putIfAbsent(tableName, new ArrayList<>());
            primaryKeyData
                .get(tableName)
                .add(new PrimaryKeyData(tableName, columnName, null, keySequence));
          }
        }
      }
    }

    for (String tableName : primaryKeyData.keySet()) {
      schema
          .getOptionalTable(tableName)
          .ifPresent(
              table -> {
                table
                    .getKeys()
                    .add(
                        new Key(
                            KeyType.PRIMARY,
                            primaryKeyData.get(tableName).stream()
                                .sorted()
                                .map(it -> new KeyColumn(it.columnName()))
                                .toList()));
              });
    }
  }

  private void populateKeys(Schema schema, DatabaseMetaData metaData, String dbSchema)
      throws SQLException {
    for (Table table : schema.getTables()) {
      var primaryKeysResultSet =
          metaData.getIndexInfo(null, dbSchema, table.getName(), false, false);
      var keys = new LinkedHashMap<String, List<KeyDataColumn>>();

      while (primaryKeysResultSet.next()) {
        String indexName = primaryKeysResultSet.getString("INDEX_NAME");
        boolean nonUnique = primaryKeysResultSet.getBoolean("NON_UNIQUE");
        String columnName = primaryKeysResultSet.getString("COLUMN_NAME");
        int ordinalPosition = primaryKeysResultSet.getInt("ORDINAL_POSITION");

        // A DRIVER MAY REPORT ROWS THAT ARE NOT INDEX COLUMNS (measured 21 X 2026 on SQL Server): getIndexInfo also answers table statistics, whose
        // COLUMN_NAME is null - and the shared reader then died with a NullPointerException inside an escape helper, which reads like a corrupt schema
        // rather than a row that should be skipped. Skipped here, by name, so the next engine that does this is already handled.
        if (indexName == null || columnName == null) {
          continue;
        }

        // THE DIRECTION COMES FROM THE DRIVER, not from a per-engine query: measured 21 X 2026, both H2 and PostgreSQL fill ASC_OR_DESC ("D" for a
        // descending column), which is what db-scheduler's `priority desc` index needs to survive a capture.
        boolean descending = "D".equalsIgnoreCase(primaryKeysResultSet.getString("ASC_OR_DESC"));

        keys.putIfAbsent(indexName + ":::" + nonUnique, new ArrayList<>());
        keys.get(indexName + ":::" + nonUnique).add(new KeyDataColumn(columnName, ordinalPosition, descending));
      }

      keys.forEach(
          (indexName, columns) -> {
            if (indexName.contains(":::true")) {
              // THE NAME OF AN INDEX IS THE USER'S, so it travels with it (owner, 21 X 2026): a restore that invents `ix_scheduled_tasks3` where the
              // database had `priority_execution_time_idx` produces a schema that differs from the one it came from. A PRIMARY KEY's name is the
              // engine's own invention and deliberately does NOT travel, because the next engine would answer with a different name for the same key.
              String declaredName = indexName.substring(0, indexName.indexOf(":::"));
              table
                  .getKeys()
                  .add(
                      new Key(
                          KeyType.INDEX,
                          columns.stream()
                              .sorted()
                              .map(
                                  it ->
                                      new KeyColumn(
                                          escapeColumnName(it.columnName()), it.descending()))
                              .toList(),
                          false,
                          false,
                          false,
                          null,
                          null,
                          declaredName));
            } else {
              if (showIncludeKey(table, indexName, columns)) {
                table
                    .getKeys()
                    .add(
                        new Key(
                            KeyType.UNIQUE,
                            columns.stream()
                                .sorted()
                                .map(it -> escapeColumnName(it.columnName()))
                                .map(KeyColumn::new)
                                .toList()));
              }
            }
          });

      if (table.getPrimaryKey() == null) {
        var uniqueKeys =
            table.getKeys().stream().filter(it -> it.getType() == KeyType.UNIQUE).toList();

        if (uniqueKeys.size() == 1) {
          table.getKeys().removeIf(it -> it.getType() == KeyType.UNIQUE);
          table.getKeys().add(new Key(KeyType.PRIMARY, uniqueKeys.getFirst().getColumns()));
        }
      }
    }
  }

  private String escapeColumnName(String columnName) {
    return StringEscapeUtils.escapeXml11(columnName.replace("\n", ""));
  }

  private boolean showIncludeKey(Table table, String indexName, List<KeyDataColumn> columns) {
    if (table.getConstraints().stream().anyMatch(it -> it.getName().equals(indexName))) {
      return false;
    }

    if (table.getPrimaryKey() != null) {
      List<String> pkColumnNames =
          table.getPrimaryKey().getColumns().stream().map(KeyColumn::getName).toList();
      List<String> keyColumnNames =
          columns.stream().sorted().map(KeyDataColumn::columnName).toList();

      return !pkColumnNames.equals(keyColumnNames);
    }

    return true;
  }

  void populateImportedKeys(Schema schema, DatabaseMetaData metaData, String dbSchema)
      throws SQLException {
    for (Table table : schema.getTables()) {
      var foreignKeys = new ArrayList<ForeignKeyData>();

      try (var resultSet = metaData.getImportedKeys(null, dbSchema, table.getName())) {
        while (resultSet.next()) {
          String fkName = resultSet.getString("FK_NAME");
          String pkTableName = resultSet.getString("PKTABLE_NAME");
          String pkColumnName = resultSet.getString("PKCOLUMN_NAME");
          String fkTableName = resultSet.getString("FKTABLE_NAME");
          String fkColumnName = resultSet.getString("FKCOLUMN_NAME");
          int keySeq = resultSet.getInt("KEY_SEQ");
          String updateRule =
              resultSet.getString(
                  "UPDATE_RULE"); // importedNoAction,importedKeyCascade,importedKeySetNull,importedKeySetDefault,importedKeyRestrict
          String deleteRule =
              resultSet.getString(
                  "DELETE_RULE"); // importedNoAction,importedKeyCascade,importedKeySetNull,importedKeySetDefault,importedKeyRestrict

          foreignKeys.add(
              new ForeignKeyData(
                  fkName,
                  pkTableName,
                  pkColumnName,
                  fkTableName,
                  fkColumnName,
                  keySeq,
                  updateRule,
                  deleteRule));
        }
      }

      table.getRelations().addAll(groupForeignKeys(foreignKeys));
    }
  }

  /**
   * Groups per-column {@link ForeignKeyData} rows (as returned by {@link
   * DatabaseMetaData#getImportedKeys}, one row per FK column) by {@code fkName} into one {@link
   * Relation} per constraint, ordered by {@code keySeq} within each group. A single-row group
   * produces a single-column {@link Relation}; a multi-row group produces a composite {@link
   * Relation} via {@link Relation#composite}.
   */
  static List<Relation> groupForeignKeys(List<ForeignKeyData> foreignKeys) {
    var byConstraint = new LinkedHashMap<String, List<ForeignKeyData>>();
    for (var foreignKey : foreignKeys) {
      byConstraint.computeIfAbsent(foreignKey.fkName(), k -> new ArrayList<>()).add(foreignKey);
    }

    var relations = new ArrayList<Relation>();
    for (var rows : byConstraint.values()) {
      var sortedRows = rows.stream().sorted().toList();
      var first = sortedRows.get(0);
      var relationType = mapDeleteRule(first.deleteRule());

      if (sortedRows.size() == 1) {
        relations.add(
            new Relation(
                first.fkTableName(),
                first.fkColumnName(),
                first.pkTableName(),
                first.pkColumnName(),
                relationType,
                false));
      } else {
        var columnPairs =
            sortedRows.stream()
                .map(row -> new ColumnPair(row.fkColumnName(), row.pkColumnName()))
                .toList();
        relations.add(
            Relation.composite(
                first.fkTableName(), first.pkTableName(), columnPairs, relationType, false));
      }
    }

    return relations;
  }

  private static RelationType mapDeleteRule(String deleteRule) {
    return switch (deleteRule) {
      case "importedNoAction" -> RelationType.DONOTHING;
      case "importedKeyCascade" -> RelationType.CASCADE;
      case "importedKeyRestrict" -> RelationType.ENFORCE;
      case "importedKeySetNull" -> RelationType.SETNULL;
      case "importedKeySetDefault" -> RelationType.SETNULL;
      default -> RelationType.DONOTHING;
    };
  }

  ColumnType getColumnType(int dataType, String typeName, boolean autoIncrement, int columnSize) {
    // A TYPE THE JDBC TYPES DO NOT NAME, MAPPED BY ITS NAME (measured 21 X 2026 on SQL Server): `datetimeoffset` arrives as a vendor code that matches no
    // java.sql.Types constant, so the chain below fell through to TEXT - a timestamp silently captured as a string, which then restores as a string.
    // SQL Server is not the only engine that does this; naming the type is the only evidence a generic reader has.
    if (typeName != null) {
      String named = typeName.trim().toLowerCase(java.util.Locale.ROOT);
      switch (named) {
        case "datetimeoffset":
          return ColumnType.TIMESTAMPTZ;
        case "datetime2", "smalldatetime":
          return ColumnType.TIMESTAMP;
        case "datetime":
          return ColumnType.TIMESTAMP;
        case "date":
          return ColumnType.DATE;
        case "time":
          return ColumnType.TIME;
        case "bit":
          return ColumnType.BOOLEAN;
        // NOT "timestamp": in PostgreSQL and H2 that NAME means a real timestamp, and in SQL Server it means a rowversion (binary). Mapping it here
        // would silently turn every PostgreSQL timestamp into a binary column - the exact class of cross-engine damage this file exists to prevent.
        case "image", "varbinary", "binary", "rowversion":
          return ColumnType.BINARY;
        case "uniqueidentifier":
          return ColumnType.UUID;
        case "ntext", "nvarchar", "nchar":
          return columnSize == Integer.MAX_VALUE || columnSize <= 0 ? ColumnType.TEXT : dataType == Types.NVARCHAR ? ColumnType.VARCHAR : ColumnType.TEXT;
        default:
          break;
      }
    }
    if (dataType == Types.INTEGER) {
      if (autoIncrement) {
        return ColumnType.SEQUENCE;
      }

      return ColumnType.INT;
    }
    if (dataType == Types.BIGINT) {
      if (autoIncrement) {
        return ColumnType.LONGSEQUENCE;
      }

      return ColumnType.LONG;
    }
    if (dataType == Types.SMALLINT) {
      return ColumnType.SHORT;
    }
    if (dataType == Types.TINYINT) {
      return ColumnType.BYTE;
    }
    if (dataType == Types.FLOAT) {
      return ColumnType.FLOAT;
    }
    if (dataType == Types.DOUBLE) {
      return ColumnType.DOUBLE;
    }
    if (dataType == Types.DECIMAL) {
      return ColumnType.DECIMAL;
    }
    if (dataType == Types.VARCHAR || dataType == Types.NVARCHAR) {
      if (typeName.equalsIgnoreCase("text") || columnSize == Integer.MAX_VALUE) {
        return ColumnType.TEXT;
      }
      return ColumnType.VARCHAR;
    }
    if (dataType == Types.CHAR || dataType == Types.NCHAR) {
      return ColumnType.CHAR;
    }
    if (dataType == Types.LONGVARCHAR || dataType == Types.LONGNVARCHAR) {
      return ColumnType.TEXT;
    }
    if (dataType == Types.BINARY
        || dataType == Types.VARBINARY
        || dataType == Types.LONGVARBINARY
        // BLOB IS THE ONE THE ENGINES REALLY REPORT for a binary column: H2 says `binary large object` and PostgreSQL says `bytea`,
        // and both arrive as Types.BLOB. Without it every binary column fell through to the "unknown -> text" line below, which is
        // how a schema CAPTURED from a live database came back with text where the database held BLOB (measured 20 X 2026).
        || dataType == Types.BLOB) {
      return ColumnType.BINARY;
    }
    if (dataType == Types.DATE) {
      return ColumnType.DATE;
    }
    if (dataType == Types.TIME) {
      return ColumnType.TIME;
    }
    if (dataType == Types.TIME_WITH_TIMEZONE) {
      return ColumnType.TIMESTAMPTZ;
    }
    // `timestamp with time zone` ARRIVES AS ITS OWN JDBC TYPE, not as TIMESTAMP - measured on PostgreSQL 17.7, where a captured
    // `timestamptz` column came back as `datetime` (the WITHOUT-time-zone type). The model HAS the distinction; the reader was
    // throwing it away, and a declaration rebuilt from that capture would have created a different column.
    if (dataType == Types.TIMESTAMP_WITH_TIMEZONE) {
      return ColumnType.TIMESTAMPTZ;
    }
    if (dataType == Types.TIMESTAMP) {
      // THE JDBC TYPE CODE CANNOT TELL THESE APART ON POSTGRESQL, and this was measured rather than assumed (20 X 2026): the
      // 42.7.11 driver reports a `timestamptz` column as Types.TIMESTAMP (93), exactly like a `timestamp` one, and says
      // `TIMESTAMP_WITH_TIMEZONE` for NEITHER. The engine's own TYPE NAME is the only thing that carries the distinction, so the
      // name decides here and the code decides everywhere else.
      String name = typeName == null ? "" : typeName.toLowerCase(java.util.Locale.ROOT);
      if (name.contains("timestamptz") || name.contains("with time zone")) {
        return ColumnType.TIMESTAMPTZ;
      }
      return ColumnType.DATETIME;
    }
    // A CHARACTER LARGE OBJECT is text with a size limit, and the model's TEXT is its nearest honest name. Handled explicitly so a
    // CLOB stops arriving through the "unknown" warning and so the intent is visible.
    if (dataType == Types.CLOB || dataType == Types.NCLOB) {
      return ColumnType.TEXT;
    }
    if (dataType == Types.BOOLEAN || dataType == Types.BIT) {
      return ColumnType.BOOLEAN;
    }
    if (dataType == Types.ARRAY) {
      return ColumnType.ARRAY;
    }
    if (typeName.equals("json")) {
      return ColumnType.JSON;
    }
    if (typeName.equals("numeric")) {
      return ColumnType.DECIMAL;
    }
    if (dataType == Types.OTHER) {
      if (typeName.equalsIgnoreCase("uuid")) {
        return ColumnType.UUID;
      }
      if (typeName.equalsIgnoreCase("jsonb")) {
        return ColumnType.JSON;
      }
      return ColumnType.VARCHAR;
    }

    // An unsupported/unmapped type falls back to TEXT with a warning rather than aborting the
    // whole run - losing one column's exact type is far better than producing no output at all
    // for the rest of the database.
    LOGGER.warn(
        "Unknown data type '{}' (typeName='{}') - falling back to text", dataType, typeName);
    return ColumnType.TEXT;
  }

  private ColumnType getElementType(int dataType, String typeName, int columnSize) {
    if (dataType != Types.ARRAY) {
      return null;
    }

    return switch (typeName) {
      case "_text" -> ColumnType.TEXT;
      case "_int2" -> ColumnType.SHORT;
      case "_int4" -> ColumnType.INT;
      case "_int8" -> ColumnType.LONG;
      default -> ColumnType.ARRAY;
    };
  }

  private int getColumnSize(ColumnType columnType, int columnSize) {
    if (columnType == ColumnType.VARCHAR
        || columnType == ColumnType.CHAR
        || columnType == ColumnType.DECIMAL) {
      return columnSize;
    }

    return 0;
  }

  private int getDecimalDigits(ColumnType columnType, int decimalDigits) {
    if (columnType == ColumnType.DECIMAL) {
      return decimalDigits;
    }

    return 0;
  }
}
