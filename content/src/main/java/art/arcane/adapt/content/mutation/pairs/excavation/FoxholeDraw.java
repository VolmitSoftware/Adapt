package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Excavation leading Ranged, third ability: shots from a Burrow shaft you dug fly as if drawn further, and mobs that
 * cannot see you do not turn on you for them. The draw itself is the client's, so a partly drawn shot is topped up
 * toward a full draw instead.
 */
public final class FoxholeDraw extends PairAbility<FoxholeDraw.Config> {
  private static final double FULL_DRAW_SPEED = 3D;
  private final ShaftLog shafts = new ShaftLog();

  public FoxholeDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().drawByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> shafts.put(player, shaft, getConfig().shaftMillis));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.shooter() instanceof PlayerRef player && e.projectile() != null && shafts.inside(player) != null
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && shafts.inside(player) != null && getActiveLevel(player) > 0
        && e.entity() instanceof LivingRef mob && !mob.hasLineOfSight(player)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shafts.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null || e.projectile() == null) {
      return Outcome.MISSED;
    }
    Vec3 velocity = e.projectile().velocity();
    double speed = velocity.length();
    if (speed <= 0.01D || speed >= FULL_DRAW_SPEED) {
      return Outcome.MISSED;
    }
    double topped = Math.min(FULL_DRAW_SPEED, speed + ((FULL_DRAW_SPEED - speed) * byLevel(getConfig().drawByLevel, use.level())));
    e.projectile().setVelocity(velocity.multiply(topped / speed));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Shots from your Burrow shaft fly as if drawn further and do not draw unseeing mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the missing draw a shot from the shaft makes up at levels 1, 2 and 3.", impact = "Higher values make quick shots fly like full draws.")
    double[] drawByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Milliseconds a dug shaft counts as your foxhole.", impact = "Higher values let you come back to older shafts.")
    long shaftMillis = 300_000L;
  }
}
