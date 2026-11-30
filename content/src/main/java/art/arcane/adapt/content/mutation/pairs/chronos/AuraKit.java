package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * What the Accelerate, Time in a Bottle, Temporal Echo, Rewind and Aberrant Touch abilities share. Once Chronos is
 * mutated those originals are fused into Time Lord, Second Chance and Frozen Moment, so each check accepts either.
 */
final class AuraKit {
  /** Accelerate's own radius at its levels, used when the original still runs. */
  static final double ACCELERATE_RADIUS = 8D;

  private AuraKit() {
  }

  /** Radius of the player's time aura: Time Lord's, or Accelerate's; 0 without either. */
  static double auraRadius(PlayerRef player) {
    TimeLord lord = PairAbility.owned(TimeLord.ID, TimeLord.class);
    int level = lord == null || !lord.isEnabled() ? 0 : lord.getActiveLevel(player);
    if (level > 0) {
      return lord.getAuraRadius(level);
    }
    ChronosAccelerate accelerate = PairAbility.owned(ChronosAccelerate.ID, ChronosAccelerate.class);
    return accelerate != null && accelerate.isEnabled() && accelerate.getActiveLevel(player) > 0 ? ACCELERATE_RADIUS : 0D;
  }

  /** True when the player can spend bottled time: Time in a Bottle, or Time Lord which fuses it. */
  static boolean bottles(PlayerRef player) {
    TimeLord lord = PairAbility.owned(TimeLord.ID, TimeLord.class);
    if (lord != null && lord.isEnabled() && lord.getActiveLevel(player) > 0) {
      return true;
    }
    ChronosTimeInABottle bottle = PairAbility.owned(ChronosTimeInABottle.ID, ChronosTimeInABottle.class);
    return bottle != null && bottle.isEnabled() && bottle.getActiveLevel(player) > 0;
  }

  /** Seconds stored in the chrono bottle in {@code hand}, 0 when it holds none. */
  static double stored(PlayerRef player, Hand hand) {
    ItemRef held = player.inventory().hand(hand);
    return ChronoTimeBottle.isBindableItem(held) ? ChronoTimeBottle.getStoredSeconds(held) : 0D;
  }

  /** Takes {@code seconds} from the chrono bottle in {@code hand}; false when it holds less. */
  static boolean spend(PlayerRef player, Hand hand, double seconds) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef held = inventory.hand(hand);
    if (!ChronoTimeBottle.isBindableItem(held)) {
      return false;
    }
    double stored = ChronoTimeBottle.getStoredSeconds(held);
    if (stored + 1.0E-6D < seconds) {
      return false;
    }
    ChronoTimeBottle.setStoredSeconds(held, Math.max(0D, stored - seconds));
    inventory.setHand(hand, held);
    return true;
  }

  static boolean echoes(PlayerRef player) {
    ChronosTemporalEcho echo = PairAbility.owned(ChronosTemporalEcho.ID, ChronosTemporalEcho.class);
    return echo != null && echo.isEnabled() && echo.getActiveLevel(player) > 0;
  }

  /** True when the player's touch can root: Aberrant Touch, or Frozen Moment which fuses it. */
  static boolean touches(PlayerRef player) {
    FrozenMoment frozen = PairAbility.owned(FrozenMoment.ID, FrozenMoment.class);
    if (frozen != null && frozen.isEnabled() && frozen.getActiveLevel(player) > 0) {
      return true;
    }
    ChronosAberrantTouch touch = PairAbility.owned(ChronosAberrantTouch.ID, ChronosAberrantTouch.class);
    return touch != null && touch.isEnabled() && touch.getActiveLevel(player) > 0;
  }

  /**
   * Up to {@code samples} distinct random loaded blocks of the player's own region within {@code radius} and two blocks above
   * or below the feet that {@code accepts}, as Accelerate samples its aura.
   */
  static List<BlockRef> sample(PlayerRef player, double radius, int samples, Predicate<BlockRef> accepts) {
    Map<BlockPos, BlockRef> found = new LinkedHashMap<>();
    Loc center = player.location();
    WorldRef world = center.world();
    int reach = Math.max(1, (int) Math.round(radius));
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (int i = 0; i < samples; i++) {
      int x = center.blockX() + random.nextInt(-reach, reach + 1);
      int y = center.blockY() + random.nextInt(-2, 3);
      int z = center.blockZ() + random.nextInt(-reach, reach + 1);
      if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
        continue;
      }
      BlockPos pos = new BlockPos(x, y, z);
      if (found.containsKey(pos)) {
        continue;
      }
      BlockRef block = world.blockAt(x, y, z);
      if (!block.isAir() && accepts.test(block)) {
        found.put(pos, block);
      }
    }
    return new ArrayList<>(found.values());
  }

  /** The type with one more copper oxidation stage, or null when it cannot age further or is waxed. */
  static Id nextCopperStage(Id type) {
    String path = type.path();
    if (!"minecraft".equals(type.namespace()) || !path.contains("copper") || path.startsWith("waxed_")
        || path.startsWith("oxidized_") || path.contains("ore") || path.startsWith("raw_")) {
      return null;
    }
    if (path.startsWith("weathered_")) {
      return Id.minecraft("oxidized_" + path.substring("weathered_".length()));
    }
    if (path.startsWith("exposed_")) {
      return Id.minecraft("weathered_" + path.substring("exposed_".length()));
    }
    return Id.minecraft("exposed_" + ("copper_block".equals(path) ? "copper" : path));
  }

  /**
   * Spots a Second Chance rewind, the one rewind a mutated Chronos keeps: the shared hourglass death save is ready
   * when the gesture or the killing blow starts, and spent by the time the rewind's teleport happens.
   */
  static final class RewindWatch {
    private static final long WINDOW_MILLIS = 1000L;
    private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();

    void armed(PlayerRef player) {
      if (ChronosHourglassGuard.DEATH_SAVE.isReady(player, System.currentTimeMillis())) {
        readyAt.put(player.uuid(), System.currentTimeMillis());
      }
    }

    boolean rewound(PlayerRef player) {
      Long at = readyAt.remove(player.uuid());
      long now = System.currentTimeMillis();
      return at != null && now - at <= WINDOW_MILLIS && !ChronosHourglassGuard.DEATH_SAVE.isReady(player, now);
    }

    void forget(UUID id) {
      readyAt.remove(id);
    }
  }
}
