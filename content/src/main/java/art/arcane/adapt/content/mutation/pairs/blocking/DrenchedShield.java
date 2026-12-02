package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.concurrent.ThreadLocalRandom;

/** Blocking leading Seaborne, third ability: while you are wet, blocked hits get an extra shield repair roll. */
public final class DrenchedShield extends PairAbility<DrenchedShield.Config> {
  public DrenchedShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(ShieldWear.TEMPER_CHANCE * byLevel(getConfig().shareOfChanceByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().repair, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    if (ShieldWear.shieldWear(e) && getActiveLevel(p) > 0 && SeaborneWet.isWet(p) && ThreadLocalRandom.current().nextDouble()
        < ShieldWear.TEMPER_CHANCE * byLevel(getConfig().shareOfChanceByLevel, getActiveLevel(p))) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int repair = getConfig().repair;
    AdaptApi.scheduler().runEntity(p, () -> ShieldWear.mend(this, p, repair, BlockingDeclarations.CUE_DRENCH), 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("While you are wet, blocked hits that wear your shield get a second repair roll.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Tempered Guard's middle-level repair chance the wet roll gets at levels 1, 2 and 3.", impact = "Higher values mend more often at sea.")
    double[] shareOfChanceByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Durability the wet roll mends, Tempered Guard's middle-level amount.", impact = "Higher values mend more each roll.")
    int repair = ShieldWear.TEMPER_REPAIR;
  }
}
