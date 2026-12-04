package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

/** Kinetics leading Unarmed, second ability: in Pocket form, the combo's grace window is longer. */
public final class SmallFists extends PairAbility<SmallFists.Config> {
  private static final Id CUE_PULSE = Id.adapt("kinetics/small_fists");
  public SmallFists(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"));
    requires(UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().graceByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef p && !ItemKinds.isMelee(p.inventory().mainHand())) {
      hold(p);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.LEFT_CLICK_AIR || e.action() == InteractAction.LEFT_CLICK_BLOCK) {
      hold(e.player());
    }
  }

  private void hold(PlayerRef p) {
    UnbrokenCombo chain = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    int chainLevel = chain == null || !chain.isEnabled() ? 0 : chain.getActiveLevel(p);
    if (chain == null || chainLevel <= 0 || getActiveLevel(p) <= 0 || !KineticsKit.pocket(p)) {
      return;
    }
    long window = chain.getComboWindowMillis(chainLevel);
    long now = System.currentTimeMillis();
    if (chain.combo.stacks(p, window, now) > 0) {
      return;
    }
    long grace = Math.round(window * byLevel(getConfig().graceByLevel, getActiveLevel(p)));
    if (chain.combo.stacks(p, grace, now) > 0) {
      fire(p, null, p.location(), false, chain);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    UnbrokenCombo chain = context(UnbrokenCombo.class);
    PlayerRef p = use.player();
    int chainLevel = chain == null || !chain.isEnabled() ? 0 : chain.getActiveLevel(p);
    if (chain == null || chainLevel <= 0) {
      return Outcome.MISSED;
    }
    long grace = Math.round(chain.getComboWindowMillis(chainLevel) * byLevel(getConfig().graceByLevel, use.level()));
    chain.combo.hold(p, chain.getMaxStacks(chainLevel), grace, System.currentTimeMillis());
    cue(p.eyeLocation().add(p.location().direction().multiply(0.6D)), KineticsKit.cue(CUE_PULSE, this), FxPriority.TRAIL,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    return Outcome.INSTANT;
  }

  @ConfigDescription("In Mass Shift's Pocket form, Combo Chain's grace window is longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long the combo grace lasts at levels 1, 2 and 3.", impact = "Higher values let a small fighter dart in and out longer.")
    double[] graceByLevel = {1.5D, 1.75D, 2D};
  }
}
