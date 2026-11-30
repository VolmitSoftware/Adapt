package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Stealth leading Herbalism, third ability: a kill made crouched among plants feeds you more. */
public final class HiddenForage extends PairAbility<HiddenForage.Config> {
  public HiddenForage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().foodByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = StealthKit.crouchedKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || !PlantCover.covered(killer)) {
      return;
    }
    fire(killer, null, killer.location(), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int food = byLevel(getConfig().foodByLevel, use.level());
    if (player.foodLevel() >= 20 && player.saturation() >= 20F) {
      return Outcome.MISSED;
    }
    player.setFoodLevel(Math.min(20, player.foodLevel() + food));
    player.setSaturation(Math.min(player.foodLevel(), player.saturation() + food));
    fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player).burst(Particles.VILLAGER_HAPPY, 5, 0.4D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A kill made crouched among plants feeds you more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra hunger and saturation per crouched kill among plants at levels 1, 2 and 3.", impact = "Higher values feed you more per kill.")
    int[] foodByLevel = {2, 3, 4};
  }
}
