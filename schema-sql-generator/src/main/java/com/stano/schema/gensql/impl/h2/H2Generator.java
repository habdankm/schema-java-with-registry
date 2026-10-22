package com.stano.schema.gensql.impl.h2;

import com.stano.schema.gensql.impl.common.ColumnConstraintGenerator;
import com.stano.schema.gensql.impl.common.IndexGenerator;
import com.stano.schema.gensql.impl.common.RelationGenerator;
import com.stano.schema.gensql.impl.common.SQLGenerator;
import com.stano.schema.gensql.impl.common.SQLGeneratorOptions;
import com.stano.schema.gensql.impl.common.TableGenerator;
import com.stano.schema.gensql.impl.common.ViewGenerator;

public class H2Generator extends SQLGenerator {

  private final TableGenerator tableGenerator;
  private final RelationGenerator relationGenerator;
  private final IndexGenerator indexGenerator;
  private final ViewGenerator viewGenerator;

  public H2Generator(SQLGeneratorOptions sqlGeneratorOptions) {

    super(sqlGeneratorOptions);

    this.tableGenerator = new H2TableGenerator(this);
    this.relationGenerator = new H2RelationGenerator(this);
    this.indexGenerator = new H2IndexGenerator(this);
    this.viewGenerator = new H2ViewGenerator(this);
  }

  /**
   * THE SCHEMA IS CREATED BEFORE ITS TABLES (measured 22 X 2026): a captured shape can live in a schema of its own - CorgiMQ keeps its queue in `mq` -
   * and H2 refuses `create table mq.x` when `mq` does not exist, while the PostgreSQL generator had emitted `create schema if not exists` all along. The
   * asymmetry was invisible until an object outside the default schema was restored.
   */
  @Override
  protected void outputHeader() {

    createSchemas();
  }

  private void createSchemas() {

    java.util.List<String> names =
        schema.getTables().stream()
            .map(com.stano.schema.model.Table::getSchemaName)
            .filter(name -> name != null && !name.equalsIgnoreCase("PUBLIC"))
            .distinct()
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .toList();

    if (names.isEmpty()) {
      return;
    }

    for (String name : names) {
      sqlWriter.println("create schema if not exists " + name + statementSeparator);
    }
    sqlWriter.println();
  }

  @Override
  protected void outputTables() {

    tableGenerator.outputTables();
  }

  @Override
  protected void outputRelations() {

    relationGenerator.outputRelations();
  }

  @Override
  protected void outputIndexes() {

    indexGenerator.outputIndexes();
  }

  @Override
  protected void outputOtherSqlTop() {}

  @Override
  protected void outputOtherSqlBottom() {}

  @Override
  protected void outputTriggers() {}

  @Override
  protected void outputFunctions() {}

  @Override
  protected void outputViews() {

    viewGenerator.outputViews();
  }

  @Override
  protected void outputProcedures() {}

  @Override
  public ColumnConstraintGenerator getColumnConstraintGenerator() {
    return new H2ColumnConstraintGenerator(this);
  }
}
