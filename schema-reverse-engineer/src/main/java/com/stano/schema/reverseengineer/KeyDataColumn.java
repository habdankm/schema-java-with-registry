package com.stano.schema.reverseengineer;

public record KeyDataColumn(String columnName, int ordinalPosition, boolean descending)
    implements Comparable<KeyDataColumn> {
  @Override
  public int compareTo(KeyDataColumn other) {
    return ordinalPosition - other.ordinalPosition;
  }
}
