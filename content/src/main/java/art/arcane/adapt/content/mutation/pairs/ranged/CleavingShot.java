package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ranged leading Axes, second ability: a fully drawn arrow that hits a mob splits on impact, and the mobs just behind
 * it take a share of the hit, as Cleave does for a swing.
 */
public final class CleavingShot extends PairAbility<CleavingShot.Config> {
  private static final ProjectileMemo<Boolean> FULL = ProjectileMemo.create();

  public CleavingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraMobsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && ArrowShots.fullDraw(e) && getActiveLevel(player) > 0) {
      FULL.set(ArrowShots.arrow(e), true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = FULL.has(e.damager()) ? ArrowShots.archer(e, getConfig().projectiles) : null;
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    FULL.remove(e.damager());
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef arrow) || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    Vec3 forward = arrow.velocity().withY(0D);
    if (forward.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 ahead = forward.normalize();
    Vec3 origin = target.location().position();
    double reach = getConfig().reach;
    List<LivingRef> behind = new ArrayList<>();
    for (EntityRef entity : target.world().nearbyEntities(origin, reach, reach, reach)) {
      if (!(entity instanceof LivingRef near) || near.uuid().equals(target.uuid()) || near.uuid().equals(use.player().uuid())
          || near.isDead()) {
        continue;
      }
      Vec3 to = near.location().position().subtract(origin).withY(0D);
      if (to.lengthSquared() > 1.0E-4D && to.lengthSquared() <= reach * reach && to.normalize().dot(ahead) >= getConfig().coneCosine
          && canDamageTarget(use.player(), near)) {
        behind.add(near);
      }
    }
    if (behind.isEmpty()) {
      return Outcome.MISSED;
    }
    behind.sort(Comparator.comparingDouble((LivingRef near) -> near.location().position().distanceSquared(origin)));
    double damage = e.damage() * byLevel(getConfig().shareByLevel, use.level());
    for (LivingRef near : behind.subList(0, Math.min(behind.size(), byLevel(getConfig().extraMobsByLevel, use.level())))) {
      near.damage(damage, use.player());
      cue(near, new FxCue(RangedFidelity.CUE_CLEAVING_SHOT, FxArgs.builder().vector("from", origin).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter.burst(Particles.SWEEP_ATTACK, 1, 0.1D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A fully drawn arrow splits on a mob, and the mobs just behind it take a share of the hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Mobs behind the target that are hit at levels 1, 2 and 3.", impact = "Higher values cleave more of a line.")
    int[] extraMobsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the arrow's damage each mob behind takes at levels 1, 2 and 3.", impact = "Higher values cleave harder.")
    double[] shareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Blocks behind the target the split reaches.", impact = "Higher values reach farther down the line.")
    double reach = 3D;
    @ConfigDoc(value = "How tightly behind the target a mob must stand, as the cosine of the cone.", impact = "Lower values cleave a wider cone.")
    double coneCosine = 0.5D;
  }
}
