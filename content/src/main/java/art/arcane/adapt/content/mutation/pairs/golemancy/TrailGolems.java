package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Comparator;
import java.util.List;

/** Golemancy leading Hunter, first ability: a mob you wound into Blood Trail is chased down by your Guardians. */
public final class TrailGolems extends PairAbility<TrailGolems.Config> {
  public TrailGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(HunterBloodTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().golemsByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef || victim.isDead()) {
      return;
    }
    PlayerRef owner = e.damager() instanceof PlayerRef direct ? direct
        : e.damager() instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef shooter ? shooter : null;
    if (owner == null || getActiveLevel(owner) <= 0 || Golems.of(victim).isPresent() || victim.tameOwner() != null
        || !HunterWounds.isWounded(victim.health() - e.finalDamage(), victim.maxHealth(), getConfig().woundShare)) {
      return;
    }
    if (Golems.level(HunterBloodTrail.ID, owner) > 0) {
      fire(owner, victim, victim.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef quarry = use.target();
    PlayerRef owner = use.player();
    if (quarry == null || !canPVE(owner, quarry)) {
      return Outcome.MISSED;
    }
    Loc at = owner.location();
    List<GolemHandle> guardians = Golems.near(owner, byLevel(getConfig().radiusByLevel, use.level()),
        (GolemHandle h) -> Golems.runs(h, GolemCoreType.GUARDIAN) && GolemCombat.enabled(h));
    if (guardians.isEmpty()) {
      return Outcome.MISSED;
    }
    guardians.sort(Comparator.comparingDouble((GolemHandle h) -> h.entity().location().distanceSquared(at)));
    int sent = Math.min(guardians.size(), byLevel(getConfig().golemsByLevel, use.level()));
    long until = System.currentTimeMillis() + getConfig().chaseMillis;
    for (GolemHandle guardian : guardians.subList(0, sent)) {
      MobRef golem = guardian.entity();
      AdaptApi.scheduler().runEntity(golem, () -> GolemancyRuntime.brain(golem).ifPresent((GolemBrain brain) -> brain.command(quarry, until)));
    }
    if (!MarkViews.entity(getId().toString(), "quarry", owner, quarry, Golems.TARGET, (int) (getConfig().chaseMillis / 50L))) {
      fx(quarry.location().add(0, quarry.height(), 0), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, owner).burst(Particles.DAMAGE_INDICATOR, 4, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Mobs you wound into a Blood Trail are chased down by your Guardian golems nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which Guardians join the chase at levels 1, 2 and 3.", impact = "Higher values send farther Guardians.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Most Guardians sent after one wounded mob at levels 1, 2 and 3.", impact = "Higher values send more of them.")
    int[] golemsByLevel = {1, 2, 64};
    @ConfigDoc(value = "Share of its health left at which a mob counts as wounded into a trail.", impact = "Higher values start chases sooner.")
    double woundShare = 0.5D;
    @ConfigDoc(value = "How long Guardians follow the trail before they return, in milliseconds.", impact = "Higher values chase longer.")
    long chaseMillis = 10_000L;
  }
}
