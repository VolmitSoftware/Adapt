package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Unarmed, first ability: a Rift Blink toward a nearby mob lands right behind it, and the next empty-handed
 * punch soon after counts as a Sucker Punch.
 */
public final class BlinkJab extends PairAbility<BlinkJab.Config> {
  private static final Id CUE = Id.adapt("rift/blink_jab");
  private static final Id PUNCH = Id.adapt("rift/blink_jab_punch");

  private final Map<UUID, Long> jabReady = playerState();

  public BlinkJab(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    RiftBlink.targetFacing(getId(), this::aim);
  }

  /**
   * Where the predicted blink lands while a mob is faced in range: behind it, turned to face its back, refreshed as
   * the player moves, so the client lands already looking at the mob.
   */
  private @Nullable Loc aim(PlayerRef player) {
    int level = getActiveLevel(player);
    LivingRef mob = level <= 0 ? null : facedMob(player, byLevel(getConfig().rangeByLevel, level));
    Loc behind = mob == null ? null : behind(player, mob);
    return behind == null ? null : behind.withRotation(yaw(mob.location().position().subtract(behind.position())), 0F);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().punchBonusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftBlinkShifts.blinked(e) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef mob = facedMob(player, byLevel(getConfig().rangeByLevel, getActiveLevel(player)));
    if (mob != null) {
      fire(player, mob, mob.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Long until = jabReady.get(player.uuid());
    if (until == null) {
      return;
    }
    jabReady.remove(player.uuid());
    RiftFidelity.clearMark(player, "blink_jab");
    int level = getActiveLevel(player);
    if (level <= 0 || System.currentTimeMillis() > until || !empty(player.inventory().mainHand())) {
      return;
    }
    e.setDamage(e.damage() + (UnarmedStrike.fist(e, player) * byLevel(getConfig().punchBonusByLevel, level)));
    cue(e.entity().location().add(0D, 1D, 0D), FxCue.of(PUNCH), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.CRIT, 12, 0D, 0D, 0D, 0.2D, 0.1D)
        .chord(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 1.0F, 1.8F, Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.7F, 1.4F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    jabReady.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    LivingRef mob = use.target();
    if (e == null || mob == null || !mob.isValid() || mob.isDead()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc behind = behind(player, mob);
    if (behind == null) {
      return Outcome.MISSED;
    }
    Vec3 face = mob.location().position().subtract(behind.position());
    if (!RiftBlinkShifts.redirect(this, e, behind)) {
      return Outcome.MISSED;
    }
    e.setTo(e.to().withRotation(yaw(face), player.location().pitch()));
    jabReady.put(player.uuid(), System.currentTimeMillis() + Math.max(0L, getConfig().punchWindowMillis));
    RiftFidelity.outline(player, "blink_jab", mob, RiftFidelity.RIFT,
        (int) Math.max(1L, getConfig().punchWindowMillis / 50L), false);
    cue(mob.location().add(0D, 1D, 0D), new FxCue(CUE, RiftCues.facing(face)), FxPriority.COMBAT, FxKind.AESTHETIC,
        player,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.REVERSE_PORTAL, 10, 0.4D));
    return Outcome.INSTANT;
  }

  /** The nearest creature within {@code range} that the player faces, not a player and not one they may not fight. */
  private @Nullable LivingRef facedMob(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction();
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : player.nearbyEntities(range, range, range)) {
      if (!(entity instanceof LivingRef mob) || mob instanceof PlayerRef || mob.isDead()
          || mob.has(EntityTrait.ARMOR_STAND) || isProtectedFriendly(player, mob)
          || !canPVE(player, mob.location())) {
        continue;
      }
      Vec3 toward = mob.location().add(0D, mob.height() * 0.5D, 0D).position().subtract(eye.position());
      double distance = toward.length();
      if (distance > range || distance < 0.01D || toward.normalize().dot(look) < getConfig().minFacing) {
        continue;
      }
      if (distance < bestDistance) {
        best = mob;
        bestDistance = distance;
      }
    }
    return best;
  }

  /** A safe spot just past the mob on the far side from the player, facing it. */
  private @Nullable Loc behind(PlayerRef player, LivingRef mob) {
    Loc at = mob.location();
    Vec3 away = at.position().subtract(player.location().position()).withY(0D);
    if (away.lengthSquared() < 0.0001D) {
      return null;
    }
    Loc spot = at.add(away.normalize().multiply((mob.width() * 0.5D) + 0.8D));
    return RiftBlinkPath.isSafeDestination(spot, player.height()) && canInteract(player, spot)
        && checkRegion(player, spot) ? spot : null;
  }

  private static float yaw(Vec3 direction) {
    return (float) Math.toDegrees(Math.atan2(-direction.x(), direction.z()));
  }

  private static boolean empty(@Nullable ItemRef item) {
    return item == null || item.isEmpty() || item.type().isAir();
  }

  @ConfigDescription("A Rift Blink toward a nearby mob lands behind it, and your next punch soon after is a Sucker Punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near a mob must be to pull the blink behind it at levels 1, 2 and 3, in blocks.", impact = "Higher values catch mobs from further away.")
    double[] rangeByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Extra punch damage, as a share of your fist damage, for the punch after the blink at levels 1, 2 and 3.", impact = "Higher values make the follow-up punch hit harder.")
    double[] punchBonusByLevel = {0.4D, 0.55D, 0.75D};
    @ConfigDoc(value = "How long after the blink the punch still counts, in milliseconds.", impact = "Higher values give more time to land the punch.")
    long punchWindowMillis = 1_000L;
    @ConfigDoc(value = "How squarely you must face a mob for the blink to target it, from -1 to 1.", impact = "Higher values need a straighter aim at the mob.")
    double minFacing = 0.7D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
