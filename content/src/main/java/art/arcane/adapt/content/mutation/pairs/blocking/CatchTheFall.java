package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Blocking leading Kinetics, third ability: part of a nearby ally's hard landing is taken on your raised shield. */
public final class CatchTheFall extends PairAbility<CatchTheFall.Config> {
  public CatchTheFall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef ally) || e.damage() <= 0D) {
      return;
    }
    double scan = getConfig().rangeByLevel[getConfig().rangeByLevel.length - 1];
    PlayerRef guard = ShieldAbility.Guard.guardFor(this, ally, scan, false,
        (PlayerRef candidate, LivingRef landing) -> byLevel(getConfig().rangeByLevel, getActiveLevel(candidate)));
    if (guard != null) {
      fire(guard, ally, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    LivingRef victim = use.target();
    PlayerRef guard = use.player();
    if (e == null || victim == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double taken = e.damage() * byLevel(getConfig().shareByLevel, use.level());
    e.setDamage(e.damage() - taken);
    ShieldAbility.Guard.takeOnShield(this, guard, taken);
    Loc to = victim.location().add(0, 1D, 0);
    GuardFx.cue(this, guard.eyeLocation(), BlockingDeclarations.CUE_INTERPOSE,
        FxArgs.builder().vector("to", to.position()).flag("soften", true).build(), FxPriority.COMBAT, guard,
        (FxEmitter emitter) -> {
          GearRigs.streak(this, guard.eyeLocation(), to.position(), GearRigs.ROD, 0.12D, 8, FxKind.AESTHETIC, guard, GearRigs.FALLBACK);
          emitter.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.2F);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Part of a nearby ally's fall damage is taken on your raised shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of an ally's fall your shield takes at levels 1, 2 and 3.", impact = "Higher values take more of the hit on your shield.")
    double[] shareByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Blocks from you an ally is covered at levels 1, 2 and 3.", impact = "Higher values cover from farther away.")
    double[] rangeByLevel = {4D, 6D, 8D};
  }
}
