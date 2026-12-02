package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Chronos, first ability: a fully drawn bow shot fires again a moment later from where it left, on
 * the same path, without an arrow. The replay is owned by the archer, so it pays XP and sets off Ranged effects like
 * the shot; it never hurts its archer or anything the archer may not hurt, and cannot be picked up.
 */
public final class ReplayedShot extends Signature<ReplayedShot.Config> {
  private static final ProjectileMemo<UUID> REPLAYS = ProjectileMemo.create();
  private final Map<UUID, Shot> shots = new ConcurrentHashMap<>();

  public ReplayedShot(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(share(level), 0), 1);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillis);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || e.force() < getConfig().fullDrawForce
        || !ShotFilter.projectile(getConfig().projectiles, arrow) || RangedProjectiles.TRIDENT.equals(arrow.type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    shots.put(player.uuid(), new Shot(arrow.type(), arrow.location(), arrow.velocity(), arrow.damage(),
        arrow.arrowPotion()));
    try {
      fire(player, null, arrow.location(), false);
    } finally {
      shots.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    UUID ownerId = REPLAYS.get(e.damager());
    if (ownerId == null) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    EntityRef target = e.entity();
    if (owner == null || !owner.isOnline() || target.uuid().equals(ownerId) || !canDamageTarget(owner, target)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shots.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Shot shot = shots.get(use.player().uuid());
    if (shot == null || shot.velocity().lengthSquared() <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = shot.damage() * share(use.level());
    int delay = Math.max(1, getConfig().delayTicks);
    Loc from = shot.from();
    fx(from, FxPriority.TRAIL, FxKind.AESTHETIC, player).particle(Particles.END_ROD, 6, 0.1D, 0.1D, 0.1D, 0.01D, 0D);
    AdaptApi.scheduler().runAt(from, () -> {
      if (!player.isOnline() || !from.world().isLoaded()) {
        return;
      }
      if (echo(player, shot, damage)) {
        return;
      }
      EntityRef spawned = from.world().spawn(shot.type(), from, (EntityRef added) -> {
        if (added instanceof ProjectileRef replay) {
          REPLAYS.set(replay, player.uuid());
          replay.setCritical(false);
          replay.setDamage(damage);
          replay.setVelocity(shot.velocity());
          replay.setArrowPotion(shot.potion());
        }
      });
      // Owned only once it is in the world, so launch handlers never take the replay for a fresh shot; the owner
      // makes an arrow collectable, so pickup is shut after.
      if (spawned instanceof ProjectileRef replay) {
        replay.setShooter(player);
        replay.setPickupRule(ArrowPickup.DISALLOWED);
      }
      fx(from, FxPriority.TRAIL, FxKind.AESTHETIC, player).particle(Particles.END_ROD, 10, 0.15D, 0.15D, 0.15D, 0.02D, 0D);
    }, delay);
    return Outcome.INSTANT;
  }

  /** Replays the shot as a translucent echo bolt from the recorded launch, flown the same way on both sides. */
  private boolean echo(PlayerRef player, Shot shot, double damage) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available() || bolts.fire(player, shot.from(), shot.velocity(), BoltSpec.builder(RangedFidelity.STYLE_ECHO_BOLT)
        .damage(damage)
        .trail(Id.adapt("afterimage"))
        .build()).isEmpty()) {
      return false;
    }
    cue(shot.from(), new FxCue(RangedFidelity.CUE_REPLAYED_SHOT, FxArgs.builder().vector("velocity", shot.velocity()).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
        });
    return true;
  }

  double share(int level) {
    return PairAbility.scaled(level, getMaxLevel(), getConfig().damageShareAtFirstLevel, getConfig().damageShareAtTopLevel);
  }

  private record Shot(Id type, Loc from, Vec3 velocity, double damage, PotionContents potion) {
  }

  @ConfigDescription("A fully drawn bow shot fires again from where it left, on the same path, without an arrow.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Share of the shot's base damage the replay deals at level 1.", impact = "Higher values make the replay hit harder.")
    double damageShareAtFirstLevel = 0.6;
    @ConfigDoc(value = "Share of the shot's base damage the replay deals at the top level.", impact = "Higher values make the replay hit harder.")
    double damageShareAtTopLevel = 1;
    @ConfigDoc(value = "Ticks between the shot and its replay.", impact = "Higher values replay the shot later.")
    int delayTicks = 30;
    @ConfigDoc(value = "Draw strength a shot needs, from 0 to 1.", impact = "Lower values replay shots that were not fully drawn.")
    float fullDrawForce = 1F;
    @ConfigDoc(value = "Cooldown after a replay, in milliseconds.", impact = "Higher values make replays rarer.")
    long cooldownMillis = 8_000L;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
  }
}
