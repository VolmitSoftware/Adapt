package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.overseer.GolemSignal;
import art.arcane.adapt.content.golem.overseer.Overseer;
import art.arcane.adapt.content.golem.overseer.OverseerReceiver;
import art.arcane.adapt.content.golem.overseer.OverseerSignal;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * Mobs that are not golems but answer an owner's Follow, Hold and Sic for a while. They take no roster entry and no cap
 * slot and are forgotten on expiry, death, their owner's logout or when they stray past {@link #LEASH_BLOCKS}.
 */
final class TemporaryCompanions {
  static final double LEASH_BLOCKS = 48D;
  static final int CHECK_TICKS = 10;
  private static final double FOLLOW_FROM = 8D;
  private static final double FOLLOW_SPEED = 1.1D;
  private static final Map<UUID, Companion> COMPANIONS = new ConcurrentHashMap<>();
  private static final CopyOnWriteArrayList<BiConsumer<MobRef, UUID>> ENDED = new CopyOnWriteArrayList<>();
  private static final OverseerReceiver RECEIVER = TemporaryCompanions::receive;

  private TemporaryCompanions() {
  }

  static boolean register(MobRef mob, UUID owner, long expiresAt) {
    if (mob == null || owner == null || !mob.isValid() || mob.isDead() || expiresAt <= System.currentTimeMillis()
        || GolemancyRuntime.handle(mob).isPresent()) {
      return false;
    }
    Companion previous = COMPANIONS.putIfAbsent(mob.uuid(), new Companion(mob, owner, expiresAt));
    if (previous != null) {
      return previous.owner.equals(owner);
    }
    Overseer.register(RECEIVER);
    schedule(COMPANIONS.get(mob.uuid()));
    return true;
  }

  static boolean registered(MobRef mob) {
    return mob != null && COMPANIONS.containsKey(mob.uuid());
  }

  static void onEnded(BiConsumer<MobRef, UUID> listener) {
    ENDED.add(listener);
  }

  static void clear() {
    COMPANIONS.clear();
    Overseer.unregister(RECEIVER);
  }

  private static void receive(OverseerSignal signal) {
    for (Companion companion : List.copyOf(COMPANIONS.values())) {
      if (companion.owner.equals(signal.owner())) {
        AdaptApi.scheduler().runEntity(companion.mob, () -> answer(companion, signal), 0L, () -> end(companion));
      }
    }
  }

  private static void answer(Companion companion, OverseerSignal signal) {
    MobRef mob = companion.mob;
    if (!mob.isValid() || mob.isDead() || !signal.inRange(mob.location())) {
      return;
    }
    switch (signal.signal()) {
      case FOLLOW -> {
        companion.holding = false;
        release(companion);
      }
      case HOLD -> {
        companion.holding = true;
        release(companion);
        mob.setTarget(null);
        mob.stopPathing();
      }
      case SIC -> {
        LivingRef target = signal.target();
        if (target != null && target.isValid() && !target.isDead()) {
          companion.holding = false;
          companion.command = target;
          companion.commandUntil = signal.commandUntilMillis();
          mob.setTarget(target);
        }
      }
    }
    signal.reached(mob);
  }

  private static void release(Companion companion) {
    if (companion.command != null && companion.command.equals(companion.mob.target())) {
      companion.mob.setTarget(null);
    }
    companion.command = null;
  }

  private static void schedule(Companion companion) {
    if (!AdaptApi.scheduler().runEntity(companion.mob, () -> tick(companion), CHECK_TICKS, () -> end(companion))) {
      end(companion);
    }
  }

  private static void tick(Companion companion) {
    MobRef mob = companion.mob;
    if (COMPANIONS.get(mob.uuid()) != companion) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(companion.owner);
    if (!mob.isValid() || mob.isDead() || owner == null || !owner.isOnline() || owner.isDead() || System.currentTimeMillis() >= companion.expiresAt
        || !owner.location().sameWorld(mob.location()) || owner.location().distanceSquared(mob.location()) > LEASH_BLOCKS * LEASH_BLOCKS) {
      end(companion);
      return;
    }
    if (companion.command != null && (System.currentTimeMillis() >= companion.commandUntil || companion.command.isDead() || !companion.command.isValid())) {
      release(companion);
    }
    Loc at = mob.location();
    if (!companion.holding && companion.command == null && mob.target() == null && owner.location().distanceSquared(at) > FOLLOW_FROM * FOLLOW_FROM) {
      mob.pathTo(owner.location(), FOLLOW_SPEED);
    }
    schedule(companion);
  }

  private static void end(Companion companion) {
    if (!COMPANIONS.remove(companion.mob.uuid(), companion)) {
      return;
    }
    for (BiConsumer<MobRef, UUID> listener : ENDED) {
      try {
        listener.accept(companion.mob, companion.owner);
      } catch (RuntimeException failure) {
        AdaptApi.log().error("A temporary companion end listener failed for " + companion.mob.uuid() + ".", failure);
      }
    }
  }

  private static final class Companion {
    private final MobRef mob;
    private final UUID owner;
    private final long expiresAt;
    private volatile boolean holding;
    private volatile LivingRef command;
    private volatile long commandUntil;

    private Companion(MobRef mob, UUID owner, long expiresAt) {
      this.mob = mob;
      this.owner = owner;
      this.expiresAt = expiresAt;
    }
  }
}
