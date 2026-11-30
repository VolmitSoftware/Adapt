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
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/**
 * Ranged leading Nether, second ability: an arrow that hits netherrack, magma or basalt bounces off it, as Ricochet
 * Bolt bounces off blocks, and comes off the bounce burning, setting what it hits alight. Mutating Ranged trades
 * Ricochet Bolt away, so the hot block gives the one bounce itself.
 */
public final class HotRicochet extends PairAbility<HotRicochet.Config> {
  private static final Set<String> HOT = Set.of("netherrack", "magma_block", "basalt", "polished_basalt", "smooth_basalt");
  private static final ProjectileMemo<Integer> BURNING = ProjectileMemo.create();
  private final RicochetHandoff handoff = new RicochetHandoff("Hot Ricochet");

  public HotRicochet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e);
    if (player == null || e.hitFace() == null || BURNING.has(e.projectile()) || !HOT.contains(e.hitBlock().type().path())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Integer ticks = BURNING.get(e.damager());
    if (ticks != null && ArrowShots.archer(e) != null) {
      e.entity().setFireTicks(Math.max(e.entity().fireTicks(), ticks));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = e.projectile();
    BlockFace face = e.hitFace();
    Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz());
    Vec3 incoming = arrow.velocity();
    Vec3 bounced = incoming.subtract(normal.multiply(2D * incoming.dot(normal))).multiply(getConfig().speedKept);
    if (bounced.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().burnTicksByLevel, use.level());
    Loc from = arrow.location().add(normal.multiply(0.2D));
    ProjectileRef copy = handoff.relaunch(arrow, from, bounced, use.player(), (ProjectileRef next) -> {
      BURNING.set(next, ticks);
      next.setFireTicks(ticks);
    });
    if (copy == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    arrow.remove();
    fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.FLAME, 8, 0.2D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows bounce off netherrack, magma and basalt and come off the bounce burning.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a target struck by the burning arrow burns at levels 1, 2 and 3.", impact = "Higher values burn longer.")
    int[] burnTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Share of its speed the arrow keeps off the bounce.", impact = "Higher values keep bounced arrows faster.")
    double speedKept = 0.8D;
  }
}
