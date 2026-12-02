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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.concurrent.ThreadLocalRandom;

/** Blocking leading Enchanting, second ability: each Unbreaking level on the shield gives blocked hits a repair chance. */
public final class UnbreakingTemper extends PairAbility<UnbreakingTemper.Config> {
  private static final Id UNBREAKING = Id.minecraft("unbreaking");

  public UnbreakingTemper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chancePerUnbreakingByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().repair, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    int unbreaking = ShieldWear.shieldWear(e) ? e.item().enchantmentLevel(UNBREAKING) : 0;
    if (unbreaking > 0 && getActiveLevel(p) > 0 && ThreadLocalRandom.current().nextDouble()
        < unbreaking * byLevel(getConfig().chancePerUnbreakingByLevel, getActiveLevel(p))) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int repair = getConfig().repair;
    AdaptApi.scheduler().runEntity(p, () -> ShieldWear.mend(this, p, repair, BlockingDeclarations.CUE_TEMPER_GLYPH), 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Each Unbreaking level on your shield gives blocked hits a chance to mend it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Repair chance per Unbreaking level at levels 1, 2 and 3.", impact = "Higher values mend Unbreaking shields more often.")
    double[] chancePerUnbreakingByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Durability each repair mends, Tempered Guard's middle-level amount.", impact = "Higher values mend more each roll.")
    int repair = ShieldWear.TEMPER_REPAIR;
  }
}
