package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RicochetHandoff;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Ranged leading Architect, first ability: your arrows bounce off blocks you placed without losing speed and gain
 * damage on each bounce, so a wall you built is a backboard for shots around corners.
 */
public final class BankShotWalls extends PairAbility<BankShotWalls.Config> {
  private static final ProjectileMemo<Integer> BOUNCES = ProjectileMemo.create();
  private final RicochetHandoff handoff = new RicochetHandoff("Bank Shot Walls");
  private final PlacedBlocks placed = new PlacedBlocks(1024);

  public BankShotWalls(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bouncesByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerBounceByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      placed.placed(e.player().uuid(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      placed.broken(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e);
    if (player == null || e.hitFace() == null || !placed.placedBy(player.uuid(), e.hitBlock())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Integer bounces = BOUNCES.get(e.damager());
    PlayerRef player = bounces == null ? null : ArrowShots.archer(e);
    if (player != null) {
      int level = Math.max(1, getActiveLevel(player));
      e.setDamage(e.damage() + (bounces * byLevel(getConfig().damagePerBounceByLevel, level)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = e.projectile();
    int done = BOUNCES.getOrDefault(arrow, 0);
    if (done >= byLevel(getConfig().bouncesByLevel, use.level())) {
      return Outcome.MISSED;
    }
    BlockFace face = e.hitFace();
    Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz());
    Vec3 incoming = arrow.velocity();
    Vec3 bounced = incoming.subtract(normal.multiply(2D * incoming.dot(normal)));
    if (bounced.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Loc from = arrow.location().add(normal.multiply(0.2D));
    int count = done + 1;
    ProjectileRef copy = handoff.relaunch(arrow, from, bounced, use.player(),
        (ProjectileRef next) -> BOUNCES.set(next, count));
    if (copy == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    arrow.remove();
    fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.CRIT, 6, 0.2D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows bounce off blocks you placed without losing speed and gain damage on each bounce.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bounces off your blocks per arrow at levels 1, 2 and 3.", impact = "Higher values allow longer bank shots.")
    int[] bouncesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Damage an arrow gains per bounce at levels 1, 2 and 3.", impact = "Higher values reward longer bank shots.")
    double[] damagePerBounceByLevel = {1D, 1.5D, 2D};
  }
}
