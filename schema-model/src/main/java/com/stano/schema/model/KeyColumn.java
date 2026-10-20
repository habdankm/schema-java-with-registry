package com.stano.schema.model;

/**
 * A single column reference within a {@link Key}, corresponding to a {@code <column name="..."/>}
 * element inside a {@code <primary>}, {@code <unique>}, or {@code <index>} block.
 *
 * <p>THE DIRECTION IS PART OF THE REFERENCE (owner, 21 X 2026): a database index can be descending, and a capture that drops the direction returns an
 * index that means something else. db-scheduler's own {@code priority_execution_time_idx} is {@code (priority DESC, execution_time ASC)}; read as
 * {@code (priority, execution_time)} it cannot serve {@code ORDER BY priority DESC} without a sort.
 */
public class KeyColumn {
  private final String name;
  private final boolean descending;

  /**
   * Creates a key column reference, ascending.
   *
   * @param name the referenced column's name
   */
  public KeyColumn(String name) {
    this(name, false);
  }

  /**
   * Creates a key column reference with its direction.
   *
   * @param name the referenced column's name
   * @param descending true for {@code DESC}, false for {@code ASC}
   */
  public KeyColumn(String name, boolean descending) {
    this.name = name;
    this.descending = descending;
  }

  /** Whether this column is ordered descending. */
  public boolean isDescending() {
    return descending;
  }

  /** Returns the referenced column's name. */
  public String getName() {
    return name;
  }
}
