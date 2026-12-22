package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

/**
 * Extra Skyrunner mid-air charges above the maximum that Quicksilver and Hit and Run hold. A mutated Agility line dashes
 * only through Skyrunner, which fuses Air Dash, so these extras reach the player there: added to the held charges
 * mid-air, banked for the next take-off on the ground, and taken back the moment a source drops, so none are banked.
 */
final class SkyCharges {
  private static final Map<Id, ToIntFunction<PlayerRef>> SOURCES = new ConcurrentHashMap<>();
  /** The extra already counted into an airborne player's held charges. */
  private static final Map<UUID, Integer> APPLIED = new ConcurrentHashMap<>();
  /** The extra banked for a grounded player's next take-off. */
  private static final Map<UUID, Integer> BANKED = new ConcurrentHashMap<>();

  private SkyCharges() {
  }

  static void contribute(Id source, ToIntFunction<PlayerRef> extra) {
    SOURCES.put(source, extra);
  }

  static void remove(Id source) {
    SOURCES.remove(source);
  }

  /** Pushes the player's current extra to Skyrunner and resends its predicted tuning; call when a source changes. */
  static void sync(PlayerRef player) {
    Skyrunner sky = skyrunner(player);
    if (sky == null) {
      return;
    }
    UUID id = player.uuid();
    int extra = extra(player);
    Integer left = sky.charges.get(id);
    if (left != null && !player.isOnGround()) {
      int applied = APPLIED.getOrDefault(id, 0);
      if (extra != applied) {
        sky.setCharges(player, left + extra - applied, sky.getMidAirCharges(sky.getActiveLevel(player)));
      }
      put(APPLIED, id, extra);
    }
    bank(sky, player, extra);
    sky.regrant(player);
  }

  static void forget(UUID player) {
    APPLIED.remove(player);
    BANKED.remove(player);
  }

  static void clear() {
    APPLIED.clear();
    BANKED.clear();
  }

  private static int extra(PlayerRef player) {
    int extra = 0;
    for (ToIntFunction<PlayerRef> source : SOURCES.values()) {
      extra += Math.max(0, source.applyAsInt(player));
    }
    return extra;
  }

  private static void bank(Skyrunner sky, PlayerRef player, int extra) {
    Integer banked = BANKED.get(player.uuid());
    if ((banked == null ? 0 : banked) != extra) {
      sky.bonusCharges(player, extra, Long.MAX_VALUE);
      put(BANKED, player.uuid(), extra);
    }
  }

  private static void put(Map<UUID, Integer> map, UUID player, int extra) {
    if (extra > 0) {
      map.put(player, extra);
    } else {
      map.remove(player);
    }
  }

  private static @Nullable Skyrunner skyrunner(PlayerRef player) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    return sky != null && sky.getActiveLevel(player) > 0 ? sky : null;
  }

  /** Follows take-offs and landings: Skyrunner spends the bank on take-off, and a landing banks the extra again. */
  static final class Watch {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerMoveEvent e) {
      if (SOURCES.isEmpty()) {
        return;
      }
      PlayerRef player = e.player();
      UUID id = player.uuid();
      if (player.isOnGround()) {
        APPLIED.remove(id);
        int extra = BANKED.containsKey(id) ? 0 : extra(player);
        Skyrunner sky = extra > 0 ? skyrunner(player) : null;
        if (sky != null) {
          bank(sky, player, extra);
        }
        return;
      }
      Integer banked = BANKED.remove(id);
      if (banked != null) {
        APPLIED.put(id, banked);
      }
    }
  }
}
