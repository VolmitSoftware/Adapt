package art.arcane.adapt.content.mutation.pairs.chronos;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * One fallen golem as Golem Hourglass keeps it in its owner's data: where it fell, when its hour runs out, its whole
 * state as JSON, the items it would have dropped and the experience it carried.
 *
 * @param shattered whether the golem's death had already left a Shattered Core, which expiry gives back
 */
record GolemHour(UUID id, UUID golem, UUID world, double x, double y, double z, long expiresAt, int experience, double height,
                 double width, int tint, boolean shattered, String snapshot, List<String> drops) {
  private static final String FIELD = "\t";
  private static final String ITEM = ",";
  private static final int FIELDS = 14;

  GolemHour {
    drops = List.copyOf(drops);
  }

  String encode() {
    StringBuilder items = new StringBuilder();
    for (String drop : drops) {
      items.append(items.isEmpty() ? "" : ITEM).append(pack(drop));
    }
    return String.join(FIELD, id.toString(), golem.toString(), world.toString(), Double.toString(x), Double.toString(y),
        Double.toString(z), Long.toString(expiresAt), Integer.toString(experience), Double.toString(height),
        Double.toString(width), Integer.toString(tint), shattered ? "1" : "0", pack(snapshot), items.toString());
  }

  static @Nullable GolemHour decode(String line) {
    String[] part = line.split(FIELD, -1);
    if (part.length != FIELDS) {
      return null;
    }
    try {
      List<String> drops = new ArrayList<>();
      if (!part[13].isEmpty()) {
        for (String item : part[13].split(ITEM)) {
          drops.add(unpack(item));
        }
      }
      return new GolemHour(UUID.fromString(part[0]), UUID.fromString(part[1]), UUID.fromString(part[2]),
          Double.parseDouble(part[3]), Double.parseDouble(part[4]), Double.parseDouble(part[5]), Long.parseLong(part[6]),
          Integer.parseInt(part[7]), Double.parseDouble(part[8]), Double.parseDouble(part[9]),
          Integer.parseInt(part[10]), "1".equals(part[11]), unpack(part[12]), drops);
    } catch (IllegalArgumentException malformed) {
      return null;
    }
  }

  private static String pack(String text) {
    return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }

  private static String unpack(String text) {
    return new String(Base64.getDecoder().decode(text), StandardCharsets.UTF_8);
  }
}
