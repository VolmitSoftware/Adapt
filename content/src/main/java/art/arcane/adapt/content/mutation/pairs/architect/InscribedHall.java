package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A bound hall: its lectern, the room's open cells, the books bound into it and the shell cells from the last fill. */
final class InscribedHall {
  private static final Id TNT = Id.minecraft("tnt");
  private static final Id TNT_MINECART = Id.minecraft("tnt_minecart");
  private static final Id END_CRYSTAL = Id.minecraft("end_crystal");
  final UUID owner;
  final BlockRef lectern;
  final List<Map<Id, Integer>> books;
  volatile Box bounds;
  volatile Set<Long> shell = Set.of();
  volatile boolean indexed;
  volatile boolean active;
  volatile int level;

  InscribedHall(UUID owner, BlockRef lectern, Box bounds, List<Map<Id, Integer>> books) {
    this.owner = owner;
    this.lectern = lectern;
    this.bounds = bounds;
    this.books = books;
  }

  /** Each enchantment the hall carries by path, at the highest level any of its books holds. */
  Map<String, Integer> enchants() {
    Map<String, Integer> merged = new LinkedHashMap<>();
    for (Map<Id, Integer> book : books) {
      book.forEach((Id enchant, Integer level) -> {
        if (InscribedHalls.HALL_ENCHANTS.contains(enchant.path())) {
          merged.merge(enchant.path(), level, Math::max);
        }
      });
    }
    return merged;
  }

  String encode() {
    List<String> written = new ArrayList<>();
    for (Map<Id, Integer> book : books) {
      List<String> parts = new ArrayList<>();
      book.forEach((Id enchant, Integer level) -> parts.add(enchant + "=" + level));
      written.add(String.join(",", parts));
    }
    return owner + ";" + lectern.x() + ";" + lectern.y() + ";" + lectern.z() + ";" + (int) bounds.minX() + ";"
        + (int) bounds.minY() + ";" + (int) bounds.minZ() + ";" + (int) bounds.maxX() + ";" + (int) bounds.maxY() + ";"
        + (int) bounds.maxZ() + ";" + String.join("|", written);
  }

  static @Nullable InscribedHall decode(WorldRef world, String line) {
    String[] part = line.split(";", -1);
    if (part.length != 11) {
      return null;
    }
    try {
      List<Map<Id, Integer>> books = new ArrayList<>();
      for (String book : part[10].split("\\|")) {
        Map<Id, Integer> enchants = new LinkedHashMap<>();
        for (String entry : book.split(",")) {
          int at = entry.lastIndexOf('=');
          if (at > 0) {
            enchants.put(Id.parse(entry.substring(0, at)), Integer.parseInt(entry.substring(at + 1)));
          }
        }
        if (!enchants.isEmpty()) {
          books.add(enchants);
        }
      }
      Box bounds = new Box(Integer.parseInt(part[4]), Integer.parseInt(part[5]), Integer.parseInt(part[6]),
          Integer.parseInt(part[7]), Integer.parseInt(part[8]), Integer.parseInt(part[9]));
      BlockRef lectern = world.blockAt(Integer.parseInt(part[1]), Integer.parseInt(part[2]), Integer.parseInt(part[3]));
      return books.isEmpty() ? null : new InscribedHall(UUID.fromString(part[0]), lectern, bounds, books);
    } catch (IllegalArgumentException malformed) {
      return null;
    }
  }

  static String key(BlockRef block) {
    return block.world().uid() + ";" + block.x() + ";" + block.y() + ";" + block.z();
  }

  static String chunkKey(UUID world, int chunkX, int chunkZ) {
    return world + ";" + chunkX + ";" + chunkZ;
  }

  static long pack(BlockRef block) {
    return ((long) (block.x() & 0x3FFFFFF) << 38) | ((long) (block.z() & 0x3FFFFFF) << 12) | (block.y() & 0xFFFL);
  }

  static void give(LivingRef living, Map<String, Integer> enchants, int ticks) {
    int protection = enchants.getOrDefault("protection", 0);
    if (protection > 0) {
      living.addEffect(EffectInstance.of(Id.minecraft("resistance"), ticks, protection >= 4 ? 1 : 0));
    }
    if (enchants.containsKey("fire_protection")) {
      living.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), ticks, 0));
    }
    if (enchants.containsKey("respiration")) {
      living.addEffect(EffectInstance.of(Id.minecraft("water_breathing"), ticks, 0));
    }
    int efficiency = enchants.getOrDefault("efficiency", 0);
    if (efficiency > 0) {
      living.addEffect(EffectInstance.of(Id.minecraft("haste"), ticks, efficiency >= 4 ? 1 : 0));
    }
    if (enchants.containsKey("swift_sneak") || enchants.containsKey("soul_speed")) {
      living.addEffect(EffectInstance.of(Id.minecraft("speed"), ticks, 0));
    }
  }

  static boolean touchesWall(InscribedHall hall, LivingRef living) {
    BlockRef feet = living.world().blockAt(living.location());
    for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
      if (hall.shell.contains(pack(feet.relative(face))) || hall.shell.contains(pack(feet.relative(face).relative(BlockFace.UP)))) {
        return true;
      }
    }
    return false;
  }

  static boolean playerExplosive(EntityRef source) {
    if (source instanceof PlayerRef) {
      return true;
    }
    if (TNT.equals(source.type())) {
      return source.responsibleEntity() instanceof PlayerRef;
    }
    return TNT_MINECART.equals(source.type()) || END_CRYSTAL.equals(source.type());
  }
}
