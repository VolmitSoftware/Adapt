package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Axes leading Unarmed, third ability: every Bark Hide stack you carry hardens your fists. */
public final class BarkKnuckles extends PairAbility<BarkKnuckles.Config> {
  public BarkKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("jungle_wood"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e);
    if (hit == null) {
      return;
    }
    ItemRef hand = hit.attacker().inventory().mainHand();
    if ((hand == null || hand.isEmpty()) && AxesKit.barkStacks(hit.attacker()) > 0) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    int stacks = AxesKit.barkStacks(use.player());
    if (e == null || stacks <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + stacks * byLevel(getConfig().damagePerStackByLevel, use.level()));
    AxeFidelity.layer(use.player(), AxesDeclarations.LAYER_BARK_KNUCKLES, stacks, 40);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Each Bark Hide stack you carry adds damage to your bare hand hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bare hand damage added per Bark Hide stack at levels 1, 2 and 3.", impact = "Higher values make bark-hardened fists hit harder.")
    double[] damagePerStackByLevel = {0.5D, 0.75D, 1D};
  }
}
