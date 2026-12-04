package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Blocking, first ability: for a moment after a blink you block from every side, and projectiles that hit
 * you then go back to their shooters.
 */
public final class BlinkBulwark extends PairAbility<BlinkBulwark.Config> {
  private static final Id CUE = Id.adapt("rift/blink_bulwark");
  private static final Id FLASH_LAYER = LayerLook.declare(Id.adapt("rift/shell_flash"), LayerLook.aura(0xC9A8FF));
  private static final Id TRAIL = Id.adapt("rift/blink_bulwark_trail");
  private static final int TRAIL_TICKS = 60;

  private final Map<UUID, Long> guardedUntil = new ConcurrentHashMap<>();
  private final Map<UUID, Double> reversed = new ConcurrentHashMap<>();
  private final BlockingMirror mirror = new BlockingMirror(this, "rift-blink-bulwark-damage",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> { });

  public BlinkBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(RiftBlink.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    guardedUntil.clear();
    reversed.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().guardMillisByLevel, level), 2), 1);
    statLore(v, Format.pc(byLevel(getConfig().sentBackByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !RiftBlinkShifts.blinked(e)) {
      return;
    }
    long guardMillis = byLevel(getConfig().guardMillisByLevel, level);
    guardedUntil.put(player.uuid(), System.currentTimeMillis() + guardMillis);
    RiftFidelity.layer(player, RiftFidelity.SHELL_LAYER, 1, RiftFidelity.RIFT, (int) Math.max(1L, guardMillis / 50L));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef projectile) {
      mirror.applyReflectedDamage(e, projectile);
      Double share = reversed.get(projectile.uuid());
      if (share != null && projectile.shooter() instanceof PlayerRef shooter && canDamageTarget(shooter, e.entity())) {
        e.setDamage(e.damage() * share);
      }
    }
    if (guardedUntil.isEmpty() || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Long until = guardedUntil.get(player.uuid());
    if (until == null) {
      return;
    }
    if (System.currentTimeMillis() > until) {
      guardedUntil.remove(player.uuid(), until);
      return;
    }
    if (e.damager() instanceof ProjectileRef projectile
        && (BlockingMirror.reflected(projectile) || reversed.containsKey(projectile.uuid()))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    guardedUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || e.isCancelled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (e.damager() instanceof ProjectileRef projectile) {
      double share = byLevel(getConfig().sentBackByLevel, use.level());
      if (!reverse(player, projectile, share)) {
        mirror.reflect(player, projectile, new BlockingMirror.Shot(getConfig().returnSpeedFactor, share, 0L, 0.08D,
            1.2D));
      }
    }
    e.setCancelled(true);
    RiftFidelity.layer(player, FLASH_LAYER, 0, RiftFidelity.TEAR, 4);
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.burst(Particles.CRIT, 4, 0.35D).sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.3F);
          RiftCues.shellRig(this, player.location().add(0D, 1D, 0D), player, 1.0D);
        });
    return Outcome.INSTANT;
  }

  /**
   * Where bolts exist the projectile itself turns back toward its shooter, owned by the player, with a void mote trail
   * behind it; false where it cannot, and the mirror sends it back instead.
   */
  private boolean reverse(PlayerRef player, ProjectileRef projectile, double share) {
    if (!BoltPort.current().available()
        || !BoltPort.current().reverse(projectile, player, getConfig().returnSpeedFactor)) {
      return false;
    }
    UUID id = projectile.uuid();
    reversed.put(id, share);
    FxAttach trail = Fx.attach(this, projectile, FxCue.of(TRAIL), FxKind.AESTHETIC, player);
    AdaptApi.scheduler().runAt(player.location(), () -> {
      trail.end();
      reversed.remove(id);
    }, TRAIL_TICKS);
    return true;
  }

  @ConfigDescription("For a moment after a blink you block from every side and send projectiles back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you block after a blink at levels 1, 2 and 3, in milliseconds.", impact = "Higher values guard you longer after each blink.")
    long[] guardMillisByLevel = {500L, 750L, 1_000L};
    @ConfigDoc(value = "Share of a projectile's damage it deals when it hits its shooter, at levels 1, 2 and 3.", impact = "Higher values make sent back projectiles hurt more.")
    double[] sentBackByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Speed of a sent back projectile as a share of its incoming speed.", impact = "Higher values return projectiles faster.")
    double returnSpeedFactor = 0.9D;
  }
}
