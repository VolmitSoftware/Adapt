package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Precision-kill checks and the trophy and head drops shared by the hunter trophy adaptations. */
public final class HunterTrophies {
  private static final DataKey<String> TROPHY_KEY = DataKey.adapt("trophy", DataCodecs.STRING);
  private static final Map<UUID, Marked> MARKED = new ConcurrentHashMap<>();

  private HunterTrophies() {
  }

  private record Marked(UUID killer, long until) {
  }

  /**
   * A kill of {@code victim} by {@code killer} before {@code untilMillis} counts as precise. Callers still skip farmed
   * kills, and player victims never count.
   */
  public static void markPrecise(PlayerRef killer, LivingRef victim, long untilMillis) {
    if (victim instanceof PlayerRef) {
      return;
    }
    long now = System.currentTimeMillis();
    MARKED.values().removeIf((Marked marked) -> marked.until() <= now);
    MARKED.put(victim.uuid(), new Marked(killer.uuid(), untilMillis));
  }

  private static boolean marked(PlayerRef killer, LivingRef victim) {
    Marked marked = MARKED.get(victim.uuid());
    return marked != null && marked.killer().equals(killer.uuid()) && marked.until() > System.currentTimeMillis()
        && !(victim instanceof PlayerRef);
  }

  public record Precision(boolean projectileKill, boolean precise) {
  }

  public record DropOutcome(boolean trophy, boolean head) {
  }

  public static DropOutcome decideDrops(double trophyRoll, double headRoll, double trophyChance, double headChance) {
    return new DropOutcome(trophyRoll <= trophyChance, headRoll <= headChance);
  }

  /** A kill is precise when the killer was sneaking, or shot the victim from at least {@code minimumRange}. */
  public static Precision precision(EntityDeathEvent e, PlayerRef killer, double minimumRange) {
    boolean projectileKill = false;
    double range = 0;
    if (e.directDamager() instanceof ProjectileRef projectile) {
      UUID shooter = projectile.shooterId();
      if (shooter != null && shooter.equals(killer.uuid())) {
        projectileKill = true;
      }
    }

    Loc killerLocation = killer.location();
    Loc victimLocation = e.entity().location();
    if (killerLocation.sameWorld(victimLocation)) {
      range = killerLocation.distance(victimLocation);
    }

    boolean rangedPrecision = projectileKill && range >= minimumRange;
    boolean stealthPrecision = killer.isSneaking();
    return new Precision(projectileKill, rangedPrecision || stealthPrecision || marked(killer, e.entity()));
  }

  /** The victim's trophy material, at most 8 of it. */
  public static ItemRef trophyDrop(Id type, int amount) {
    String material = switch (type.isMinecraft() ? type.path() : "") {
      case "creeper" -> "gunpowder";
      case "skeleton", "bogged", "wither_skeleton", "stray" -> "bone";
      case "zombie", "zombified_piglin", "husk", "drowned", "frostbite" -> "rotten_flesh";
      case "spider", "cave_spider" -> "string";
      case "blaze" -> "blaze_powder";
      case "enderman" -> "ender_pearl";
      case "witch" -> "redstone";
      case "piglin", "piglin_brute", "hoglin", "zoglin" -> "porkchop";
      default -> "leather";
    };
    return AdaptApi.platform().host().items().create(Id.minecraft(material), Math.min(8, amount));
  }

  /** The victim's head, or null when it has none. A {@code natural} kill stamps the head with its species. */
  public static @Nullable ItemRef headDrop(Id type, boolean natural) {
    String material = switch (type.isMinecraft() ? type.path() : "") {
      case "creeper" -> "creeper_head";
      case "skeleton", "stray", "bogged" -> "skeleton_skull";
      case "wither_skeleton" -> "wither_skeleton_skull";
      case "zombie", "husk", "drowned", "frostbite", "zombified_piglin" -> "zombie_head";
      case "piglin", "piglin_brute" -> "piglin_head";
      default -> null;
    };
    if (material == null) {
      return null;
    }
    ItemRef head = AdaptApi.platform().host().items().create(Id.minecraft(material));
    if (natural) {
      head.data().set(TROPHY_KEY, type.toString());
    }
    return head;
  }

  /** The species a naturally taken head was stamped with, or null. */
  public static @Nullable Id trophySpecies(ItemRef head) {
    if (head == null || head.isEmpty() || !head.data().has(TROPHY_KEY)) {
      return null;
    }
    try {
      return Id.parse(head.data().get(TROPHY_KEY));
    } catch (IllegalArgumentException invalid) {
      return null;
    }
  }
}
