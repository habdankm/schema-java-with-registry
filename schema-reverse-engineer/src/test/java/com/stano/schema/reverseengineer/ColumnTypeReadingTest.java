package com.stano.schema.reverseengineer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.stano.schema.model.ColumnType;
import java.sql.Types;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * WHAT THE ENGINES REALLY REPORT, mapped to the model. Each case below is a type a CAPTURE lost before 20 X 2026 (it fell through to
 * "unknown -> text"), and each is named after the engine that reports it, because the mapping is only ever needed for a real one.
 */
@DisplayName("reading a column type from a live database")
class ColumnTypeReadingTest {

  private final SchemaReader reader = new SchemaReader();

  @Test
  @DisplayName("a BLOB (H2's `binary large object`, PostgreSQL's `bytea`) is BINARY, not TEXT")
  void blobIsBinary() {
    assertEquals(ColumnType.BINARY, reader.getColumnType(Types.BLOB, "blob", false, 0));
  }

  @Test
  @DisplayName("`timestamp with time zone` is TIMESTAMPTZ, and loses nothing in the capture")
  void timestampWithTimeZoneIsTimestamptz() {
    assertEquals(
        ColumnType.TIMESTAMPTZ,
        reader.getColumnType(Types.TIMESTAMP_WITH_TIMEZONE, "timestamptz", false, 0));
    assertEquals(ColumnType.DATETIME, reader.getColumnType(Types.TIMESTAMP, "timestamp", false, 0));
  }

  @Test
  @DisplayName("PostgreSQL's driver reports timestamptz as TIMESTAMP, so the TYPE NAME has to decide")
  void postgresTimestamptzIsDecidedByItsName() {
    assertEquals(
        ColumnType.TIMESTAMPTZ,
        reader.getColumnType(Types.TIMESTAMP, "timestamptz", false, 0),
        "measured: pgjdbc 42.7.11 reports jdbc=93 for a timestamptz column");
    assertEquals(
        ColumnType.TIMESTAMPTZ,
        reader.getColumnType(Types.TIMESTAMP, "timestamp with time zone", false, 0));
    assertEquals(
        ColumnType.DATETIME,
        reader.getColumnType(Types.TIMESTAMP, "timestamp", false, 0),
        "the WITHOUT-time-zone type keeps its own answer");
  }

  @Test
  @DisplayName("a CLOB is TEXT, and says so instead of arriving through the unknown-type warning")
  void clobIsText() {
    assertEquals(ColumnType.TEXT, reader.getColumnType(Types.CLOB, "clob", false, 0));
    assertEquals(ColumnType.TEXT, reader.getColumnType(Types.NCLOB, "nclob", false, 0));
  }

  @Test
  @DisplayName("the types that already worked keep working")
  void theOldOnesStillWork() {
    assertEquals(ColumnType.BINARY, reader.getColumnType(Types.VARBINARY, "varbinary", false, 0));
    assertEquals(ColumnType.BOOLEAN, reader.getColumnType(Types.BOOLEAN, "boolean", false, 0));
    assertEquals(ColumnType.LONG, reader.getColumnType(Types.BIGINT, "bigint", false, 0));
    assertEquals(ColumnType.SHORT, reader.getColumnType(Types.SMALLINT, "smallint", false, 0));
  }
}
