package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Stealth leading Swords, second ability: while you hold a sword, a mob swinging at your Shadow Decoy is cut back with a
 * Bloody Blade bleed.
 */
public final class DecoyBlade extends PairAbility<DecoyBlade.Config> {
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef source, double dealt) -> {
  });

  public DecoyBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    StealthKit.DecoyHit hit = StealthKit.decoyHit(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || !ItemKinds.isSword(hit.owner().inventory().mainHand())) {
      return;
    }
    if (fire(hit.owner(), hit.attacker(), hit.decoy().location(), false)) {
      StealthKit.swingBack(hit.decoy(), Hand.MAIN_HAND);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (use.target() == null) {
      return Outcome.MISSED;
    }
    double perPulse = getConfig().bleedPerPulse * byLevel(getConfig().strengthByLevel, use.level());
    int pulses = SwordBleed.procCount(getConfig().bleedMillis);
    if (!bleed.start(use.target(), use.player(), perPulse, pulses)) {
      return Outcome.MISSED;
    }
    cue(use.target().location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("decoy_counter")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D)
        .burst(Particles.DAMAGE_INDICATOR, 4, 0.3D));
    return Outcome.lasting(use.target(), (int) (getConfig().bleedMillis / 50L));
  }

  @ConfigDescription("A mob swinging at your decoy while you hold a sword is cut back with a bleed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bleed strength at levels 1, 2 and 3, as a share of the full bleed.", impact = "Higher values bleed hunters harder.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full bleed damage per pulse, before the level share.", impact = "Higher values make the bleed hurt more.")
    double bleedPerPulse = 1D;
    @ConfigDoc(value = "How long the bleed lasts, in milliseconds.", impact = "Higher values add more bleed pulses.")
    long bleedMillis = 3_000L;
  }
}
