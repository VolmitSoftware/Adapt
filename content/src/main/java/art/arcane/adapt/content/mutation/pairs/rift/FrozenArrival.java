package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Chronos, third ability: a mob Ender Taglock sends away arrives held in time, pinned in place as a Stasis
 * Field pins it and unable to land a hit until the hold ends.
 */
public final class FrozenArrival extends PairAbility<FrozenArrival.Config> {
  private static final Id CUE = Id.adapt("rift/frozen_arrival");

  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final DataKey<String> TAGLOCK = DataKey.adapt(RiftEnderTaglock.TARGET_KEY_NAME, DataCodecs.STRING);
  private static final int PIN_STRENGTH = 6;
  private static final double ARRIVED_SQUARED = 2.25D;
  private static final int MAX_HELD = 512;
  private final Map<UUID, Long> heldUntil = new ConcurrentHashMap<>();

  public FrozenArrival(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blue_ice"));
    RiftEnderTaglock.onArrival(Id.adapt("rift/frozen_arrival"), this::arrived);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  /** Where the taglock flies as its own projectile there is no pearl hit, so the arrival itself sets off the hold. */
  private void arrived(PlayerRef thrower, LivingRef target) {
    if (RiftFidelity.registered() && !(target instanceof PlayerRef) && thrower.isOnline()
        && getActiveLevel(thrower) > 0 && target.isValid() && !target.isDead()) {
      fire(thrower, target, target.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    if (e.isCancelled() || RiftFidelity.registered() || !ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef thrower)
        || getActiveLevel(thrower) <= 0) {
      return;
    }
    String raw = pearl.data().get(TAGLOCK);
    UUID targetId;
    try {
      targetId = raw == null ? null : UUID.fromString(raw);
    } catch (IllegalArgumentException invalid) {
      return;
    }
    EntityRef entity = targetId == null ? null : AdaptApi.platform().host().entity(targetId);
    if (entity instanceof LivingRef target && !(target instanceof PlayerRef)) {
      Loc destination = destination(e);
      AdaptApi.scheduler().runEntity(target, () -> watch(thrower, target, destination, getConfig().arrivalWaitTicks), 1);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!heldUntil.isEmpty() && e.damager() != null && held(e.damager().uuid())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    if (heldUntil.size() >= MAX_HELD) {
      long now = System.currentTimeMillis();
      heldUntil.values().removeIf((Long until) -> until <= now);
    }
    UUID id = target.uuid();
    Long until = System.currentTimeMillis() + (ticks * 50L);
    heldUntil.put(id, until);
    AdaptApi.scheduler().runEntity(target, () -> heldUntil.remove(id, until), ticks);
    if (!ChronosTime.freeze(target, ticks)) {
      ChronosStasisField.applyStasis(this, target, PIN_STRENGTH, -PIN_STRENGTH, ticks);
      target.setVelocity(Vec3.ZERO);
    }
    cue(target, FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> {
      cueFx.sound(Sounds.BLOCK_BELL_RESONATE, 0.6F, 1.6F);
      ChronosCues.marksRig(this, target.location(), FxKind.AESTHETIC, use.player(), 1.4D, 0.9D);
    });
    return Outcome.lasting(target, ticks);
  }

  /** Waits on the target's thread for the taglock teleport to land it at the pearl, then holds it. */
  private void watch(PlayerRef thrower, LivingRef target, Loc destination, int ticksLeft) {
    if (!target.isValid() || target.isDead() || !thrower.isOnline()) {
      return;
    }
    Loc at = target.location();
    if (at.sameWorld(destination) && at.distanceSquared(destination) <= ARRIVED_SQUARED) {
      fire(thrower, target, at, false);
    } else if (ticksLeft > 0) {
      AdaptApi.scheduler().runEntity(target, () -> watch(thrower, target, destination, ticksLeft - 1), 1);
    }
  }

  private boolean held(UUID id) {
    Long until = heldUntil.get(id);
    if (until == null) {
      return false;
    }
    if (until > System.currentTimeMillis()) {
      return true;
    }
    heldUntil.remove(id, until);
    return false;
  }

  /** Where Ender Taglock sends the target: the pearl, or just off the face of the block it hit. */
  private static Loc destination(ProjectileHitEvent e) {
    Loc base = e.projectile().location();
    BlockFace face = e.hitFace();
    if (e.hitBlock() != null && face != null) {
      Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz()).normalize();
      base = e.hitBlock().location().add(0.5D, 0.5D, 0.5D).add(normal.multiply(0.6D));
    }
    return base.add(0D, 0.05D, 0D);
  }

  @ConfigDescription("A mob Ender Taglock sends away arrives pinned in place and unable to attack for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the mob is held after it arrives, at levels 1, 2 and 3, in ticks.", impact = "Higher values hold sent mobs longer.")
    int[] holdTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Longest the hold waits for the taglocked mob to arrive after the pearl lands, in ticks.", impact = "Higher values still catch slow cross-region teleports; lower values give up sooner.")
    int arrivalWaitTicks = 60;
  }
}
