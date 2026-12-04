package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.ArrayList;
import java.util.List;

/**
 * Axes leading Brewing, third ability: Sunder also wears down the target's good potion effects. Each axe hit on a
 * Sundered target cuts their remaining time, and from level 2 a hit at full stacks clears the longest one.
 */
public final class SunderedBrew extends PairAbility<SunderedBrew.Config> {
  public SunderedBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutPerStackByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().clearLevel), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || AxesKit.sunderStacks(hit.attacker(), hit.target()) <= 0 || good(hit.target()).isEmpty()) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> good = good(target);
    if (good.isEmpty()) {
      return Outcome.MISSED;
    }
    int stacks = AxesKit.sunderStacks(use.player(), target);
    boolean full = use.level() >= getConfig().clearLevel && stacks >= AxesKit.sunderCap(use.player());
    EffectInstance longest = good.get(0);
    for (EffectInstance effect : good) {
      if (effect.durationTicks() > longest.durationTicks()) {
        longest = effect;
      }
    }
    double keep = Math.max(0D, 1D - byLevel(getConfig().cutPerStackByLevel, use.level()));
    AxesKit.cue(this, target, full ? AxesDeclarations.CUE_BROKEN_BREW : AxesDeclarations.CUE_GREYED_BREW,
        FxArgs.builder().number("stacks", stacks).build(), FxPriority.COMBAT, use.player(), () -> {
        });
    for (EffectInstance effect : good) {
      target.removeEffect(effect.type());
      if (full && effect == longest) {
        continue;
      }
      int left = (int) Math.round(effect.durationTicks() * keep);
      if (left > 0) {
        target.addEffect(EffectInstance.of(effect.type(), left, effect.amplifier()).withAmbient(effect.ambient())
            .withParticles(effect.particles()).withIcon(effect.icon()));
      }
    }
    return Outcome.INSTANT;
  }

  private static List<EffectInstance> good(LivingRef target) {
    List<EffectInstance> good = new ArrayList<>();
    for (EffectInstance effect : target.effects()) {
      if (!effect.isInfinite()
          && AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.BENEFICIAL) {
        good.add(effect);
      }
    }
    return good;
  }

  @ConfigDescription("Axe hits on a Sundered target cut its good potion effects short, and clear one at full stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each good effect's remaining time a hit takes at levels 1, 2 and 3.", impact = "Higher values strip buffs faster.")
    double[] cutPerStackByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Level from which a hit at full Sunder stacks clears the longest good effect.", impact = "Lower values unlock the clear sooner.")
    int clearLevel = 2;
  }
}
