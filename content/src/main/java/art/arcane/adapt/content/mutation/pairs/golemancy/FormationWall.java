package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Golemancy leading Blocking, second ability: golems guarding you in formation cut the damage of shots that pass
 * them on the way to you, as Shield Wall does for players behind a shield.
 */
public final class FormationWall extends PairAbility<FormationWall.Config> {
  public FormationWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef owner) || !(e.damager() instanceof ProjectileRef shot)
        || getActiveLevel(owner) <= 0 || e.damage() <= 0D) {
      return;
    }
    EntityRef origin = shot.shooter() != null ? shot.shooter() : shot;
    if (wall(owner, origin) != null) {
      fire(owner, null, owner.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, use.level())));
    fx(use.player().location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.CRIT, 5, 0.3D);
    return Outcome.INSTANT;
  }

  /** A following golem standing across the line from {@code origin} to the player, or null. */
  private @Nullable GolemHandle wall(PlayerRef owner, EntityRef origin) {
    if (!origin.location().sameWorld(owner.location())) {
      return null;
    }
    Vec3 to = owner.location().position();
    Vec3 from = origin.location().position();
    Vec3 line = to.subtract(from);
    double length = line.length();
    if (length < 1.0E-3D) {
      return null;
    }
    Vec3 unit = line.multiply(1D / length);
    double width = getConfig().wallWidth;
    for (GolemHandle golem : Golems.near(owner, getConfig().formationRadius,
        (GolemHandle h) -> h.state().mode() == GolemMode.FOLLOW)) {
      Vec3 at = golem.entity().location().position().subtract(from);
      double along = at.dot(unit);
      if (along <= 0D || along >= length) {
        continue;
      }
      Vec3 off = at.subtract(unit.multiply(along));
      if (Math.abs(off.x()) <= width && Math.abs(off.z()) <= width && Math.abs(off.y()) <= getConfig().wallHeight) {
        return golem;
      }
    }
    return null;
  }

  @ConfigDescription("Golems following you cut the damage of shots that pass them on the way to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a shot's damage taken away when it passes a golem at levels 1, 2 and 3.", impact = "Higher values make the wall safer to hide behind.")
    double[] reductionByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Blocks from you within which following golems form the wall.", impact = "Higher values count golems farther out.")
    double formationRadius = 8D;
    @ConfigDoc(value = "Sideways distance from a shot's path within which a golem blocks it, in blocks.", impact = "Higher values let golems cover wider angles.")
    double wallWidth = 1.2D;
    @ConfigDoc(value = "Height distance from a shot's path within which a golem blocks it, in blocks.", impact = "Higher values cover shots from above and below.")
    double wallHeight = 2.5D;
  }
}
