package com.stano.schema.parser.xmlparser;

import com.stano.schema.model.Key;
import com.stano.schema.model.KeyColumn;
import com.stano.schema.model.KeyType;
import com.stano.schema.model.Schema;
import com.stano.schema.model.Table;
import java.util.ArrayList;
import java.util.List;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;

public class KeyContentHandler extends AbstractContentHandler {
  private final Table table;
  private final TableContentHandler tableContentHandler;

  private KeyType keyType;
  private boolean cluster;
  private boolean compress;
  private boolean unique;
  private String include;
  private String filter;
  private List<KeyColumn> columns = new ArrayList<>();
  /** The index's own name when the declaration gives one (owner, 21 X 2026); empty means "let the generator name it". */
  private String keyName;

  protected KeyContentHandler(Schema schema, Table table, TableContentHandler tableContentHandler) {
    super(null, schema);

    this.table = table;
    this.tableContentHandler = tableContentHandler;
  }

  @Override
  public void startElement(String namespaceURI, String localName, String qName, Attributes atts)
      throws SAXException {
    if (localName.equals("primary") || localName.equals("unique") || localName.equals("index")) {
      keyType = KeyType.valueOf(localName.toUpperCase());
      cluster = Boolean.parseBoolean(atts.getValue("cluster"));
      compress = Boolean.parseBoolean(atts.getValue("compress"));
      include = blankToNull(atts.getValue("include"));
      filter = blankToNull(atts.getValue("where"));
      keyName = blankToNull(atts.getValue("name"));
      columns.clear();
    } else if (localName.equals("column")) {
      // A COLUMN OF A KEY MAY BE DESCENDING (owner, 21 X 2026): dropping the direction returns an index that means something else. `direction="desc"` is
      // the spelling the schema uses; anything else (absent, "asc") is ascending, so an old declaration parses exactly as before.
      String direction = atts.getValue("direction");
      columns.add(new KeyColumn(atts.getValue("name"), direction != null && direction.trim().equalsIgnoreCase("desc")));
    }
  }

  @Override
  public void endElement(String namespaceURI, String localName, String qName) throws SAXException {
    switch (localName) {
      case "keys" -> tableContentHandler.contentHandler = null;
      case "primary" -> {
        if (filter != null) {
          throw new SAXException("<primary> does not support a 'where' predicate");
        }
        table.getKeys().add(new Key(keyType, columns, cluster, compress, true, include, null, keyName));
      }
      case "unique" -> {
        if (filter != null && cluster) {
          throw new SAXException(
              "<unique> with a 'where' predicate cannot be clustered (cluster=\"true\")");
        }
        if (filter != null) {
          table
              .getIndexes()
              .add(new Key(KeyType.INDEX, columns, false, compress, true, include, filter, keyName));
        } else {
          table.getKeys().add(new Key(keyType, columns, cluster, compress, true, include, null, keyName));
        }
      }
      case "index" ->
          table
              .getIndexes()
              .add(new Key(keyType, columns, false, compress, unique, include, filter, keyName));
    }
  }

  /**
   * An attribute the schema gives a default of "" and an attribute that is absent are the SAME
   * THING here, and the validator makes the first look like a value: it injects the XSD defaults
   * into the Attributes set, so where and include arrive as "" instead of null. Treating "" as "a
   * predicate exists" threw away perfectly valid keys and hid two of the parser own tests until the
   * schema started validating.
   */
  private static String blankToNull(String value) {
    return value == null || value.isEmpty() ? null : value;
  }
}
