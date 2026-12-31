package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Hunter leading Trag'Oul, first ability: while a mob carries your blood trail, each melee hit on it also strikes the
 * nearest mob of its kind for part of the hit, as Globe of Pain spreads pain.
 */
public final class BleedingKin extends PairAbility<BleedingKin.Config> {
  public BleedingKin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat != null && HunterKit.trailed(combat.attacker(), combat.target())) {
      fire(combat.attacker(), combat.target(), null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef struck = use.target();
    LivingRef kin = struck == null ? null : kin(use.player(), struck, byLevel(getConfig().reachByLevel, use.level()));
    if (e == null || kin == null) {
      return Outcome.MISSED;
    }
    double damage = e.finalDamage() * byLevel(getConfig().shareByLevel, use.level());
    Vec3 from = struck.location().add(0D, struck.height() * 0.5D, 0D).position();
    AdaptApi.scheduler().runEntity(kin, () -> {
      AbilityDamage.deal(kin, damage, use.player());
      cue(kin.location().add(0D, kin.height() * 0.5D, 0D), new FxCue(HunterFidelity.CUE_BLEEDING_KIN, FxArgs.builder().vector("from", from).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter
          .burst(Particles.DAMAGE_INDICATOR, 3, 0.3D));
    });
    return Outcome.INSTANT;
  }

  private @Nullable LivingRef kin(PlayerRef player, LivingRef struck, double reach) {
    LivingRef best = null;
    double bestSquared = reach * reach;
    for (EntityRef entity : struck.nearbyEntities(reach, reach, reach)) {
      if (entity instanceof LivingRef other && !(other instanceof PlayerRef) && other.type().equals(struck.type())
          && !other.uuid().equals(struck.uuid()) && !other.isDead() && canDamageTarget(player, other)) {
        double squared = other.location().distanceSquared(struck.location());
        if (squared <= bestSquared) {
          bestSquared = squared;
          best = other;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Hits on a trailed mob also strike the nearest mob of its kind for part of the hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the kin may be at levels 1, 2 and 3, in blocks.", impact = "Higher values reach kin farther away.")
    double[] reachByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Share of the hit the kin takes at levels 1, 2 and 3.", impact = "Higher values spread more pain.")
    double[] shareByLevel = {0.4D, 0.55D, 0.7D};
  }
}
