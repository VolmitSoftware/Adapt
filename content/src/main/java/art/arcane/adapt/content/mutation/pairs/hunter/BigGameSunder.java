package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Hunter leading Axes, third ability: each Sundering Cleave layer on big game adds damage, a bonus on top of Apex
 * Predator, which stands in for Big Game Hunter.
 */
public final class BigGameSunder extends PairAbility<BigGameSunder.Config> {
  private static final LegacyModifierKey SUNDER = LegacyModifierKey.of(Id.of("adapt", "upgraded-axes-sundering-cleave"));

  public BigGameSunder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
    requires(ApexPredator.ID, SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusPerStackByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null || !HunterBigGameHunter.isLargeQuarry(combat.target())) {
      return;
    }
    PlayerRef player = combat.attacker();
    if (HunterKit.apex(player) == null || HunterKit.level(player, SunderingCleave.ID) <= 0) {
      return;
    }
    fire(player, combat.target(), null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    SunderingCleave sunder = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (e == null || target == null || sunder == null) {
      return Outcome.MISSED;
    }
    int stacks = stacks(target, sunder.getShredPerStack(sunder.getActiveLevel(use.player())));
    if (stacks <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + (stacks * byLevel(getConfig().bonusPerStackByLevel, use.level()))));
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(HunterPairCues.BIG_GAME_SUNDER, FxArgs.builder().integer("stacks", stacks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
        .burst(Particles.CRIT, 3 + stacks, 0.3D));
    return Outcome.INSTANT;
  }

  /** Sunder layers on the target, read from the armor it took away. */
  static int stacks(LivingRef target, double shredPerStack) {
    if (shredPerStack <= 0D) {
      return 0;
    }
    double shred = 0D;
    for (AttributeMod modifier : SUNDER.find(target, Attributes.ARMOR)) {
      shred -= modifier.amount();
    }
    return (int) Math.round(shred / shredPerStack);
  }

  @ConfigDescription("Each Sundering Cleave layer on big game adds to your damage against it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added per Sundering Cleave layer on big game at levels 1, 2 and 3. 0.03 is 3%.", impact = "Higher values make sundered big game fall faster.")
    double[] bonusPerStackByLevel = {0.03D, 0.04D, 0.05D};
  }
}
