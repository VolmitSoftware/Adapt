package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Unarmed leading Stealth, third ability: a Shockwave Clap inside your own smoke blows a cloud of it forward over the
 * mobs in front of you.
 */
public final class SmokeClap extends ClapAbility<SmokeClap.Config> {
  private final StealthSmoke smoke = new StealthSmoke(this);

  public SmokeClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PhantomDecoy decoy = PairAbility.owned(PhantomDecoy.ID, PhantomDecoy.class);
    if (decoy == null || !decoy.isEnabled() || !decoy.smoke.isConcealed(player)) {
      return Outcome.MISSED;
    }
    Loc origin = player.location();
    Loc ahead = origin.add(origin.direction().normalize().multiply(byLevel(getConfig().distanceByLevel, use.level())))
        .add(0D, 1D, 0D);
    smoke.release(player, ahead, getConfig().cloudRadius, getConfig().cloudPulses);
    push(player);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    smoke.close();
    super.unregister();
  }

  @ConfigDescription("A Shockwave Clap inside your own smoke blows a cloud of it forward.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Blocks ahead the smoke lands at levels 1, 2 and 3.", impact = "Higher values cover mobs farther away.")
    double[] distanceByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Radius of the blown cloud in blocks.", impact = "Higher values cover more mobs.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Pulses the blown cloud lasts, half a second each.", impact = "Higher values keep it longer.")
    int cloudPulses = 8;
  }
}
