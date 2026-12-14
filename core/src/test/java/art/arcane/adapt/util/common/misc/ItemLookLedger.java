package art.arcane.adapt.util.common.misc;

import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.engine.item.look.LookModel;
import art.arcane.adapt.platform.value.Id;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Every built-in look ever released, live and retired, as {@value #RESOURCE} lists them: one tab-separated row of
 * number, key, material and model each. Rows are only ever appended.
 */
public final class ItemLookLedger {
  public static final String RESOURCE = "art/arcane/adapt/util/common/misc/item-looks.tsv";

  private ItemLookLedger() {
  }

  public static List<ItemLook> rows() {
    try (InputStream in = ItemLookLedger.class.getClassLoader().getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new IllegalStateException("Missing " + RESOURCE);
      }
      List<ItemLook> rows = new ArrayList<>();
      for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
        if (line.isBlank() || line.startsWith("#")) {
          continue;
        }
        String[] cells = line.split("\t");
        if (cells.length != 4) {
          throw new IllegalStateException(RESOURCE + ": not four cells in '" + line + "'");
        }
        rows.add(new ItemLook(Id.adapt(cells[1]), Id.parse(cells[2]), LookModel.named(cells[3]), Integer.parseInt(cells[0])));
      }
      return List.copyOf(rows);
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
  }
}
