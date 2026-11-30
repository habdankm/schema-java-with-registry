package com.stano.schema.genmigration.impl.postgresql;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stano.schema.diff.ChangeSet;
import com.stano.schema.diff.change.AddColumnChange;
import com.stano.schema.diff.change.AddConstraintChange;
import com.stano.schema.diff.change.AddFunctionChange;
import com.stano.schema.diff.change.AddKeyChange;
import com.stano.schema.diff.change.AddProcedureChange;
import com.stano.schema.diff.change.AddRelationChange;
import com.stano.schema.diff.change.AddTableChange;
import com.stano.schema.diff.change.AddViewChange;
import com.stano.schema.diff.change.DropColumnChange;
import com.stano.schema.diff.change.DropConstraintChange;
import com.stano.schema.diff.change.DropFunctionChange;
import com.stano.schema.diff.change.DropKeyChange;
import com.stano.schema.diff.change.DropProcedureChange;
import com.stano.schema.diff.change.DropRelationChange;
import com.stano.schema.diff.change.DropTableChange;
import com.stano.schema.diff.change.RenameColumnChange;
import com.stano.schema.diff.change.RenameTableChange;
import com.stano.schema.genmigration.impl.common.MigrationGeneratorOptions;
import com.stano.schema.model.Column;
import com.stano.schema.model.ColumnPair;
import com.stano.schema.model.ColumnType;
import com.stano.schema.model.Constraint;
import com.stano.schema.model.DatabaseType;
import com.stano.schema.model.EnumType;
import com.stano.schema.model.EnumValue;
import com.stano.schema.model.Function;
import com.stano.schema.model.Key;
import com.stano.schema.model.KeyColumn;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.Procedure;
import com.stano.schema.model.Relation;
import com.stano.schema.model.RelationType;
import com.stano.schema.model.Schema;
import com.stano.schema.model.View;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PostgreSQLMigrationGenerator")
class PostgreSQLMigrationGeneratorTest {

  @Test
  @DisplayName("generates CREATE TABLE for add-table change")
  void generatesCreateTable() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new AddTableChange("users"));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS users ()"));
  }

  @Test
  @DisplayName("generates DROP TABLE IF EXISTS for drop-table change")
  void generatesDropTable() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new DropTableChange("users"));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.contains("DROP TABLE IF EXISTS users"));
  }

  @Test
  @DisplayName("generates ADD COLUMN for add-column change")
  void generatesAddColumn() {
    ChangeSet changeSet = new ChangeSet();
    Column col =
        new Column(
            "email", ColumnType.VARCHAR, 255, 0, false, null, null, null, null, null, null, null);
    changeSet.addChange(new AddColumnChange("users", col));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("ALTER TABLE users ADD COLUMN")),
        () -> assertTrue(sql.contains("email")),
        // the declared length survives: varchar(255), not text
        () -> assertTrue(sql.contains("varchar(255)"), sql));
  }

  @Test
  @DisplayName("add-column emits a CHECK constraint matching min/max bounds")
  void generatesAddColumnMinMaxCheckConstraint() {
    ChangeSet changeSet = new ChangeSet();
    Column col =
        new Column("price", ColumnType.INT, 0, 0, false, null, null, null, "0", "100", null, null);
    changeSet.addChange(new AddColumnChange("product", col));

    Schema schema = new Schema(null);
    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL, schema);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(
        sql.contains("ADD CONSTRAINT ck_product_price_")
            && sql.contains("check(price >= 0 and price <= 100)"),
        "expected a min/max CHECK constraint, got: " + sql);
  }

  @Test
  @DisplayName("add-column does not emit a CHECK constraint for enum columns (native enum type)")
  void generatesAddColumnEnumDoesNotEmitCheckConstraint() {
    EnumType enumType = new EnumType("status_type");
    enumType.addValue(new EnumValue("ACTIVE", "A"));
    enumType.addValue(new EnumValue("INACTIVE", "I"));
    Schema schema = new Schema(null);
    schema.addEnumType(enumType);

    ChangeSet changeSet = new ChangeSet();
    Column col =
        new Column(
            "status",
            ColumnType.ENUM,
            0,
            0,
            true,
            null,
            null,
            null,
            null,
            null,
            "status_type",
            null);
    changeSet.addChange(new AddColumnChange("location", col));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL, schema);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertFalse(sql.toLowerCase().contains("check"), "expected no CHECK constraint, got: " + sql);
  }

  @Test
  @DisplayName("generates PRIMARY KEY for add-key change")
  void generatesAddPrimaryKey() {
    ChangeSet changeSet = new ChangeSet();
    List<KeyColumn> cols = new ArrayList<>();
    cols.add(new KeyColumn("id"));
    Key key = new Key(KeyType.PRIMARY, cols);
    changeSet.addChange(new AddKeyChange("users", key, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.contains("PRIMARY KEY"));
  }

  @Test
  @DisplayName("guards ADD unique key with a pg_constraint existence check")
  void generatesUniqueIndex() {
    ChangeSet changeSet = new ChangeSet();
    List<KeyColumn> cols = new ArrayList<>();
    cols.add(new KeyColumn("email"));
    Key key = new Key(KeyType.UNIQUE, cols);
    changeSet.addChange(new AddKeyChange("users", key, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("DO $$"), "got: " + sql),
        () -> assertTrue(sql.contains("FROM pg_constraint WHERE conname ="), "got: " + sql),
        () -> assertTrue(sql.contains("ADD CONSTRAINT ak_users1 UNIQUE (email)"), "got: " + sql));
  }

  @Test
  @DisplayName("guards DROP unique key with a DROP CONSTRAINT IF EXISTS")
  void generatesDropUniqueKey() {
    ChangeSet changeSet = new ChangeSet();
    List<KeyColumn> cols = new ArrayList<>();
    cols.add(new KeyColumn("email"));
    Key key = new Key(KeyType.UNIQUE, cols);
    changeSet.addChange(new DropKeyChange("users", key, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(
        sql.contains("ALTER TABLE users DROP CONSTRAINT IF EXISTS ak_users1"), "got: " + sql);
  }

  @Test
  @DisplayName("generates unique filtered index for a promoted unique+where index key")
  void generatesUniqueFilteredIndex() {
    ChangeSet changeSet = new ChangeSet();
    List<KeyColumn> cols = new ArrayList<>();
    cols.add(new KeyColumn("parent_id"));
    Key key = new Key(KeyType.INDEX, cols, false, false, true, null, "parent_id is not null");
    changeSet.addChange(new AddKeyChange("users", key, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("CREATE UNIQUE INDEX")),
        () -> assertTrue(sql.contains("WHERE parent_id is not null")));
  }

  @Test
  @DisplayName("generates FOREIGN KEY for add-relation change")
  void generatesAddRelation() {
    ChangeSet changeSet = new ChangeSet();
    Relation rel = new Relation("posts", "user_id", "users", "id", RelationType.CASCADE, false);
    changeSet.addChange(new AddRelationChange(rel, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("FOREIGN KEY")),
        () -> assertTrue(sql.contains("ON DELETE CASCADE")));
  }

  @Test
  @DisplayName("generates composite FOREIGN KEY listing all column pairs for add-relation change")
  void generatesAddCompositeRelationListsAllColumnPairs() {
    ChangeSet changeSet = new ChangeSet();
    Relation rel =
        Relation.composite(
            "assignments",
            "properties",
            List.of(
                new ColumnPair("parent_assignment_id", "id"),
                new ColumnPair("property_id", "property_id")),
            RelationType.CASCADE,
            false);
    changeSet.addChange(new AddRelationChange(rel, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () ->
            assertTrue(
                sql.contains("FOREIGN KEY (parent_assignment_id, property_id)"),
                "expected both source columns listed, got: " + sql),
        () ->
            assertTrue(
                sql.contains("REFERENCES properties(id, property_id)"),
                "expected both referenced columns listed, got: " + sql));
  }

  @Test
  @DisplayName("generates CREATE VIEW for add-view change")
  void generatesAddView() {
    ChangeSet changeSet = new ChangeSet();
    View view =
        new View(null, "user_posts", "SELECT u.id, p.title FROM users u JOIN posts p", null);
    changeSet.addChange(new AddViewChange(view));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("CREATE OR REPLACE VIEW")),
        () -> assertTrue(sql.contains("user_posts")));
  }

  @Test
  @DisplayName("generates RENAME TO for rename-table change")
  void generatesRenameTable() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new RenameTableChange("customer", "customers"));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(() -> assertTrue(sql.contains("ALTER TABLE IF EXISTS customer RENAME TO customers")));
  }

  @Test
  @DisplayName("generates RENAME COLUMN for rename-column change")
  void generatesRenameColumn() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new RenameColumnChange("customers", "name", "full_name"));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("ALTER TABLE customers RENAME COLUMN name TO full_name")));
  }

  @Test
  @DisplayName("generates function SQL for add-function change with matching database type")
  void generatesAddFunction() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(
        new AddFunctionChange(
            new Function(
                null,
                "fn_greet",
                DatabaseType.POSTGRESQL,
                "CREATE OR REPLACE FUNCTION fn_greet()")));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    assertTrue(sw.toString().contains("CREATE OR REPLACE FUNCTION fn_greet()"));
  }

  @Test
  @DisplayName("skips add-function change for non-matching database type")
  void skipsAddFunctionForWrongDatabaseType() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(
        new AddFunctionChange(
            new Function(null, "fn_greet", DatabaseType.SQL_SERVER, "CREATE FUNCTION fn_greet()")));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    assertTrue(sw.toString().isBlank());
  }

  @Test
  @DisplayName("generates DROP FUNCTION IF EXISTS for drop-function change")
  void generatesDropFunction() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new DropFunctionChange("fn_greet", DatabaseType.POSTGRESQL));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    assertTrue(sw.toString().contains("DROP FUNCTION IF EXISTS fn_greet CASCADE"));
  }

  @Test
  @DisplayName("generates procedure SQL for add-procedure change with matching database type")
  void generatesAddProcedure() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(
        new AddProcedureChange(
            new Procedure(
                null, "sp_audit", DatabaseType.POSTGRESQL, "CREATE PROCEDURE sp_audit()")));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    assertTrue(sw.toString().contains("CREATE PROCEDURE sp_audit()"));
  }

  @Test
  @DisplayName("generates DROP PROCEDURE IF EXISTS for drop-procedure change")
  void generatesDropProcedure() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new DropProcedureChange("sp_audit", DatabaseType.POSTGRESQL));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    assertTrue(sw.toString().contains("DROP PROCEDURE IF EXISTS sp_audit CASCADE"));
  }

  @Test
  @DisplayName("emits TODO comment for rename candidate before DROP COLUMN")
  void emitsTodoCommentForRenameCandidate() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new DropColumnChange("users", "first_name", List.of("full_name")));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("-- TODO: possible rename?")),
        () -> assertTrue(sql.contains("RENAME COLUMN first_name TO full_name")),
        () -> assertTrue(sql.contains("ALTER TABLE users DROP COLUMN IF EXISTS first_name")));

    int todoIdx = sql.indexOf("-- TODO:");
    int dropIdx = sql.indexOf("ALTER TABLE users DROP COLUMN IF EXISTS");
    assertTrue(todoIdx < dropIdx, "TODO comment should appear before DROP COLUMN");
  }

  @Test
  @DisplayName("includes statement separator in output")
  void includesStatementSeparator() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new AddTableChange("users"));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL, ";");
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.contains(";"));
  }

  @Test
  @DisplayName("guards ADD PRIMARY KEY with a pg_constraint existence check")
  void generatesAddPrimaryKeyIsGuarded() {
    ChangeSet changeSet = new ChangeSet();
    List<KeyColumn> cols = new ArrayList<>();
    cols.add(new KeyColumn("id"));
    Key key = new Key(KeyType.PRIMARY, cols);
    changeSet.addChange(new AddKeyChange("orders", key, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("DO $$"), "expected a guarded DO block, got: " + sql),
        () -> assertTrue(sql.contains("FROM pg_constraint WHERE conname ="), "got: " + sql),
        () -> assertTrue(sql.contains("ADD CONSTRAINT pk_orders PRIMARY KEY (id)"), "got: " + sql));
  }

  @Test
  @DisplayName("guards ADD CONSTRAINT with a pg_constraint existence check")
  void generatesAddConstraintIsGuarded() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(
        new AddConstraintChange(
            "orders", new Constraint("ck_orders_total", "total >= 0", DatabaseType.POSTGRESQL)));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("DO $$"), "expected a guarded DO block, got: " + sql),
        () -> assertTrue(sql.contains("conname = 'ck_orders_total'"), "got: " + sql),
        () ->
            assertTrue(
                sql.contains("ADD CONSTRAINT ck_orders_total CHECK (total >= 0)"), "got: " + sql));
  }

  @Test
  @DisplayName("generates DROP CONSTRAINT IF EXISTS for drop-constraint change")
  void generatesDropConstraintUsesIfExists() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new DropConstraintChange("orders", "ck_orders_total", null));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.contains("DROP CONSTRAINT IF EXISTS ck_orders_total"), "got: " + sql);
  }

  @Test
  @DisplayName("skips a constraint/view targeting a different dialect")
  void skipsChangesTargetingADifferentDialect() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(
        new AddConstraintChange(
            "orders", new Constraint("ck_orders_total", "total >= 0", DatabaseType.SQL_SERVER)));
    changeSet.addChange(new DropConstraintChange("orders", "ck_old", DatabaseType.SQL_SERVER));
    changeSet.addChange(
        new com.stano.schema.diff.change.AddViewChange(
            new com.stano.schema.model.View(
                null, "v_orders", "select id from orders", DatabaseType.SQL_SERVER)));
    changeSet.addChange(
        new com.stano.schema.diff.change.DropViewChange("v_old_orders", DatabaseType.SQL_SERVER));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.isBlank(), "expected no SQL Server-targeted SQL, got: " + sql);
  }

  @Test
  @DisplayName("guards ADD RELATION with a pg_constraint existence check")
  void generatesAddRelationIsGuarded() {
    ChangeSet changeSet = new ChangeSet();
    Relation rel =
        new Relation("orders", "customer_id", "customers", "id", RelationType.CASCADE, false);
    changeSet.addChange(new AddRelationChange(rel, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("DO $$"), "expected a guarded DO block, got: " + sql),
        () ->
            assertTrue(
                sql.contains("FOREIGN KEY (customer_id) REFERENCES customers(id)"), "got: " + sql));
  }

  @Test
  @DisplayName("generates DROP CONSTRAINT IF EXISTS for drop-relation change")
  void generatesDropRelationUsesIfExists() {
    ChangeSet changeSet = new ChangeSet();
    Relation rel =
        new Relation("orders", "customer_id", "customers", "id", RelationType.CASCADE, false);
    changeSet.addChange(new DropRelationChange(rel, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.contains("DROP CONSTRAINT IF EXISTS fk_orders1"), "got: " + sql);
  }

  @Test
  @DisplayName("generates DROP CONSTRAINT IF EXISTS for drop-primary-key change")
  void generatesDropPrimaryKeyUsesIfExists() {
    ChangeSet changeSet = new ChangeSet();
    List<KeyColumn> cols = new ArrayList<>();
    cols.add(new KeyColumn("id"));
    Key key = new Key(KeyType.PRIMARY, cols);
    changeSet.addChange(new DropKeyChange("orders", key, 1));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertTrue(sql.contains("DROP CONSTRAINT IF EXISTS pk_orders"), "got: " + sql);
  }

  @Test
  @DisplayName("guards RENAME COLUMN with an information_schema existence check")
  void generatesRenameColumnIsGuarded() {
    ChangeSet changeSet = new ChangeSet();
    changeSet.addChange(new RenameColumnChange("users", "first_name", "given_name"));

    StringWriter sw = new StringWriter();
    PrintWriter pw = new PrintWriter(sw);
    MigrationGeneratorOptions opts =
        new MigrationGeneratorOptions(changeSet, pw, DatabaseType.POSTGRESQL);
    PostgreSQLMigrationGenerator gen = new PostgreSQLMigrationGenerator(opts);
    gen.generate();

    String sql = sw.toString();
    assertAll(
        () -> assertTrue(sql.contains("DO $$"), "expected a guarded DO block, got: " + sql),
        () ->
            assertTrue(
                sql.contains(
                    "FROM information_schema.columns WHERE table_name = 'users' AND column_name ="
                        + " 'first_name'"),
                "got: " + sql),
        () -> assertTrue(sql.contains("RENAME COLUMN first_name TO given_name"), "got: " + sql));
  }
}
