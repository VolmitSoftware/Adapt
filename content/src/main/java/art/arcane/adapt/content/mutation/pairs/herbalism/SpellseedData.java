package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Base64;
import java.util.List;
import java.util.UUID;

/** The planted books Spellseed keeps: what is stored per chunk, and the anvil price a planting is charged. */
final class SpellseedData {
  private static final String SEPARATOR = ";";
  private static final int FIELDS = 7;

  private SpellseedData() {
  }

  /** One planted book: where, whose, the book as planted, and how far it has ripened in growth milliseconds. */
  static final class Seed {
    final UUID world;
    final int x;
    final int y;
    final int z;
    final UUID owner;
    final ItemRef book;
    long progress;
    boolean ripe;

    Seed(UUID world, int x, int y, int z, UUID owner, ItemRef book, long progress, boolean ripe) {
      this.world = world;
      this.x = x;
      this.y = y;
      this.z = z;
      this.owner = owner;
      this.book = book;
      this.progress = progress;
      this.ripe = ripe;
    }

    String key() {
      return key(world, x, y, z);
    }

    static String key(UUID world, int x, int y, int z) {
      return world + SEPARATOR + x + SEPARATOR + y + SEPARATOR + z;
    }

    int chunkX() {
      return x >> 4;
    }

    int chunkZ() {
      return z >> 4;
    }

    BlockRef block(WorldRef at) {
      return at.blockAt(x, y, z);
    }
  }

  static String encode(Seed seed) {
    String book = Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serializeItems(List.of(seed.book)));
    return String.join(SEPARATOR, Integer.toString(seed.x), Integer.toString(seed.y), Integer.toString(seed.z),
        seed.owner.toString(), Long.toString(seed.progress), Boolean.toString(seed.ripe), book);
  }

  static @Nullable Seed decode(UUID world, String line) {
    String[] parts = line.split(SEPARATOR, FIELDS);
    if (parts.length != FIELDS) {
      return null;
    }
    try {
      List<ItemRef> items = AdaptApi.platform().host().items().deserializeItems(Base64.getDecoder().decode(parts[6]));
      if (items.isEmpty() || items.get(0).isEmpty()) {
        return null;
      }
      return new Seed(world, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
          UUID.fromString(parts[3]), items.get(0), Long.parseLong(parts[4]), Boolean.parseBoolean(parts[5]));
    } catch (IllegalArgumentException | IllegalStateException e) {
      return null;
    }
  }

  /**
   * The levels the anvil charges to merge two copies of an {@code enchantment} book into one at {@code resultLevel}:
   * the enchantment's book multiplier from {@code table} ({@code id=multiplier} entries, paths without namespace) times
   * the result level, as vanilla prices the enchantments of the second book.
   */
  static int anvilCost(Id enchantment, int resultLevel, List<String> table, int fallback) {
    int multiplier = fallback;
    for (String entry : table) {
      int split = entry.indexOf('=');
      if (split > 0 && entry.substring(0, split).trim().equals(enchantment.path())) {
        try {
          multiplier = Integer.parseInt(entry.substring(split + 1).trim());
        } catch (NumberFormatException ignored) {
          multiplier = fallback;
        }
        break;
      }
    }
    return Math.max(1, multiplier) * resultLevel;
  }
}
