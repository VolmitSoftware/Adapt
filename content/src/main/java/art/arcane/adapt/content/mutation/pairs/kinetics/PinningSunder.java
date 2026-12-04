package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Kinetics leading Axes, third ability: with an axe in the off hand, an Impale Pin hit also sunders armor. */
public final class PinningSunder extends PairAbility<PinningSunder.Config> {
  private static final Id CUE_NOTCH = Id.adapt("kinetics/sunder_notch");
  private static final Id LAYER_NOTCHES = LayerLook.declare(Id.adapt("kinetics/sunder_notches"), LayerLook.crack(LayerLook.Anchor.CHEST));
  private final AxeSunderMarks sunder = new AxeSunderMarks(this, Id.of("adapt", "kinetics-pinning-sunder"),
      (LivingRef target) -> { }, (PlayerRef player) -> { });

  public PinningSunder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lantern"));
    requires(KineticsImpalePin.ID);
  }

  @Override
  public void unregister() {
    sunder.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxStacksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && ItemKinds.isAxe(combat.attacker().inventory().offHand())
        && KineticsKit.pins(combat.attacker(), combat.target())) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid()) {
      return Outcome.MISSED;
    }
    sunder.apply(use.player(), target, byLevel(getConfig().maxStacksByLevel, use.level()), getConfig().shredPerStack,
        getConfig().toughnessRatio, getConfig().sunderTicks);
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(LAYER_NOTCHES).value(byLevel(getConfig().maxStacksByLevel, use.level()))
          .forTicks((int) getConfig().sunderTicks));
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_NOTCH, KineticsKit.args(this)
        .vector("direction", target.location().position().subtract(use.player().location().position()).withY(0D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("With an axe in your off hand, a spear hit that pins with Impale Pin also sunders armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Sunder stacks from pins at levels 1, 2 and 3.", impact = "Higher values let repeat pins strip more armor.")
    int[] maxStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Armor taken per Sunder stack.", impact = "Higher values strip armor faster.")
    double shredPerStack = 1.5D;
    @ConfigDoc(value = "Toughness taken per stack, as a share of the armor taken.", impact = "Higher values strip toughness too.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Time the sundered armor stays off, in ticks.", impact = "Higher values keep armor off longer.")
    int sunderTicks = 120;
  }
}
