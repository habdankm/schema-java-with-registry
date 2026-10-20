package com.stano.schema.reverseengineer;

import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnType;
import com.stano.schema.model.Constraint;
import com.stano.schema.model.Key;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.Relation;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import java.io.PrintWriter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.text.StringEscapeUtils;

/**
 * Serializes a {@link Schema} model to the vendor-neutral XML schema definition format understood
 * by the rest of the library (the {@code http://stano.com/database} namespace).
 *
 * <p>The generated document contains a {@code <table>} element for each table in the schema,
 * including its columns, primary/unique/index keys, relations, and check constraints, in the order
 * they appear on the {@link Table} model.
 */
public class SchemaWriter {
  private final PrintWriter out;
  private final boolean withEngineAwareSchemaName;

  /**
   * Creates a writer that serializes schemas to the given output, with the behaviour this library
   * has always had: a table whose schema is "public" (or carries no name) is written flat under
   * <database>.
   *
   * @param out the writer that the generated XML is printed to
   */
  public SchemaWriter(PrintWriter out) {
    this(out, false);
  }

  /**
   * Creates a writer that keeps a schema own name in the document when asked, instead of assuming
   * "public" is every engine default. On, the H2 definition says PUBLIC instead of losing it.
   *
   * @param out the writer that the generated XML is printed to
   * @param withEngineAwareSchemaName whether a schema own name is kept in the document
   */
  public SchemaWriter(PrintWriter out, boolean withEngineAwareSchemaName) {
    this.out = out;
    this.withEngineAwareSchemaName = withEngineAwareSchemaName;
  }

  /**
   * Writes the given schema as a complete XML document, including the XML declaration and the root
   * {@code <database>} element containing one {@code <table>} element per table.
   *
   * @param schema the schema to serialize
   */
  public void outputSchema(Schema schema) {
    out.println("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
    out.println(
"""
<database xmlns="http://stano.com/database"
          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
          xsi:schemaLocation="http://stano.com/database http://schema.stano.com/schema.xsd"
          version="1.0">\
""");

    // Off, tables whose schema is "public" (or carries no name) are written flat, which is what
    // this library
    // has always done. On, every NAMED schema is wrapped in <schema name="..."> - including the
    // name an
    // engine happens to call its default - so the name round-trips instead of being silently
    // discarded.
    Map<String, List<Table>> tablesBySchema = new LinkedHashMap<>();
    for (Table table : schema.getTables()) {
      String schemaName = table.getSchemaName();
      String key =
          (schemaName == null
                  || schemaName.isBlank()
                  || (!withEngineAwareSchemaName && schemaName.equalsIgnoreCase("public")))
              ? ""
              : schemaName;
      tablesBySchema.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(table);
    }

    boolean first = true;
    for (Map.Entry<String, List<Table>> entry : tablesBySchema.entrySet()) {
      String schemaName = entry.getKey();
      List<Table> tables = entry.getValue();

      if (!schemaName.isEmpty()) {
        if (!first) {
          out.println();
        }
        out.printf("  <schema name=\"%s\">\n", schemaName);
      }

      for (int i = 0; i < tables.size(); i++) {
        if (!first) {
          out.println();
        }
        first = false;
        outputTable(tables.get(i));
      }

      if (!schemaName.isEmpty()) {
        out.println("  </schema>");
      }
    }

    out.println("</database>");
  }

  private void outputTable(Table table) {
    out.printf("  <table name=\"%s\">\n", table.getName());

    if (!table.getColumns().isEmpty()) {
      out.printf("    <columns>\n");
      table.getColumns().forEach(this::outputColumn);
      out.printf("    </columns>\n");
    }

    if (!table.getKeys().isEmpty()) {
      boolean hasUniqueOrIndexKeys =
          table.getKeys().stream()
              .anyMatch(key -> key.getType() == KeyType.UNIQUE || key.getType() == KeyType.INDEX);

      if (table.getPrimaryKey() == null && hasUniqueOrIndexKeys) {
        throw new PkLessTableHasKeysException(table.getName());
      }

      out.printf("    <keys>\n");

      if (table.getPrimaryKey() != null) {
        outputPrimaryKey(table.getPrimaryKey());
      }

      outputUniqueKeys(table.getKeys());
      outputIndexKeys(table.getKeys());
      out.printf("    </keys>\n");
    }

    if (!table.getRelations().isEmpty()) {
      out.printf("    <relations>\n");
      table.getRelations().forEach(this::outputRelation);
      out.printf("    </relations>\n");
    }

    if (!table.getConstraints().isEmpty()) {
      outputConstraints(table.getConstraints());
    }

    out.printf("  </table>\n");
  }

  private void outputColumn(Column column) {
    var name = column.getName();
    var columnType = column.getType();
    var length = column.getLength();
    var scale = column.getScale();

    if (columnType == ColumnType.ARRAY) {
      if (column.isRequired()) {
        out.printf(
            "      <column name=\"%s\" type=\"%s\" elementType=\"%s\" required=\"true\"/>\n",
            name,
            columnType.toString().toLowerCase(),
            column.getElementType().toString().toLowerCase());
      } else {
        out.printf(
            "      <column name=\"%s\" type=\"%s\" elementType=\"%s\"/>\n",
            name,
            columnType.toString().toLowerCase(),
            column.getElementType().toString().toLowerCase());
      }
    } else {
      if (column.isRequired()) {
        out.printf(
            "      <column name=\"%s\" type=\"%s\"%s required=\"true\"%s%s/>\n",
            name,
            columnType.toString().toLowerCase(),
            lengthScale(length, scale),
            defaultConstraint(column),
            generatedValue(column));
      } else {
        out.printf(
            "      <column name=\"%s\" type=\"%s\"%s%s%s/>\n",
            name,
            columnType.toString().toLowerCase(),
            lengthScale(length, scale),
            defaultConstraint(column),
            generatedValue(column));
      }
    }
  }

  private String lengthScale(int length, int scale) {
    if (length == 0 && scale == 0) {
      return "";
    }

    if (length > 0 && scale == 0) {
      return String.format(" length=\"%d\"", length);
    }

    return String.format(" length=\"%d\" scale=\"%d\"", length, scale);
  }

  private String defaultConstraint(Column column) {
    String defaultValue = column.getDefaultConstraint();

    if (defaultValue == null
        || (column.getType() == ColumnType.SEQUENCE
            || column.getType() == ColumnType.LONGSEQUENCE)) {
      return "";
    }

    return String.format(" default=\"%s\"", defaultValue);
  }

  private String generatedValue(Column column) {
    String generatedValue = column.getGenerated();

    if (generatedValue == null) {
      return "";
    }

    return String.format(
        " generated=\"%s\"", StringEscapeUtils.escapeXml11(generatedValue.replace("\n", "")));
  }

  private void outputRelation(Relation relation) {
    if (relation.isComposite()) {
      out.printf(
          "      <compositeRelation table=\"%s\" type=\"%s\">\n",
          relation.getToTableName(), relation.getType().toString().toLowerCase());
      for (var columnPair : relation.getColumnPairs()) {
        out.printf(
            "        <column src=\"%s\" name=\"%s\"/>\n",
            columnPair.getFromColumnName(), columnPair.getToColumnName());
      }
      out.printf("      </compositeRelation>\n");
    } else {
      out.printf(
          "      <relation src=\"%s\" table=\"%s\" column=\"%s\" type=\"%s\"/>\n",
          relation.getFromColumnName(),
          relation.getToTableName(),
          relation.getToColumnName(),
          relation.getType().toString().toLowerCase());
    }
  }

  private void outputPrimaryKey(Key key) {
    out.printf("      <primary>\n");
    outputKeyColumns(key);
    out.printf("      </primary>\n");
  }

  private void outputUniqueKeys(List<Key> keys) {
    var uniqueKeys = keys.stream().filter(key -> key.getType() == KeyType.UNIQUE).toList();

    uniqueKeys.forEach(
        key -> {
          out.printf("      <unique>\n");
          outputKeyColumns(key);
          out.printf("      </unique>\n");
        });
  }

  private void outputIndexKeys(List<Key> keys) {
    var indexKeys = keys.stream().filter(key -> key.getType() == KeyType.INDEX).toList();

    indexKeys.forEach(
        key -> {
          // THE NAME IS PART OF THE INDEX (owner, 21 X 2026): without it a capture followed by a restore renames every index, and a diff, a migration
          // or a rollback then compares two schemas that differ only in what the generator invented.
          String declaredName = key.getName().orElse(null);
          out.printf(
              declaredName == null ? "      <index>\n" : "      <index name=\"%s\">\n",
              declaredName == null ? new Object[] {} : new Object[] {declaredName});
          outputKeyColumns(key);
          out.printf("      </index>\n");
        });
  }

  private void outputConstraints(List<Constraint> constraints) {
    out.printf("    <constraints>\n");
    constraints.forEach(this::outputConstraint);
    out.printf("    </constraints>\n");
  }

  private void outputConstraint(Constraint constraint) {
    out.printf("      <constraint name=\"%s\">\n", constraint.getName());
    out.printf("        <![CDATA[\n");
    out.printf("        %s\n", constraint.getSql());
    out.printf("        ]]>\n");
    out.printf("      </constraint>\n");
  }

  private void outputKeyColumns(Key key) {
    key.getColumns()
        .forEach(
            keyColumn -> {
              // A DESCENDING COLUMN IS PART OF WHAT THE INDEX MEANS, and dropping it returns an index that cannot serve the same queries.
              out.printf(
                  keyColumn.isDescending()
                      ? "        <column name=\"%s\" direction=\"desc\"/>\n"
                      : "        <column name=\"%s\"/>\n",
                  keyColumn.getName());
            });
  }
}
