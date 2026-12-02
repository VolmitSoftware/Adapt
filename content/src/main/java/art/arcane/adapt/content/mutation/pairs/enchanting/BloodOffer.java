package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Enchanting leading TragOul, first ability: the levels an enchant takes are paid back the next tick and taken from
 * your health instead, never leaving you below one heart.
 */
public final class BloodOffer extends PairAbility<BloodOffer.Config> {
  public BloodOffer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healthPerLevelByLevel, level), 1), 1);
    statLore(v, byLevel(getConfig().levelsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || e.enchantsToAdd().isEmpty()) {
      return;
    }
    fire(player, null, e.table().location().add(0.5D, 1D, 0.5D), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EnchantItemEvent e = context(EnchantItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double perLevel = byLevel(getConfig().healthPerLevelByLevel, use.level());
    double spare = player.health() - getConfig().healthKept;
    int levels = Math.min(Math.min(e.button() + 1, byLevel(getConfig().levelsByLevel, use.level())), (int) Math.floor(spare / perLevel));
    if (levels <= 0) {
      return Outcome.MISSED;
    }
    int levelBefore = player.level();
    AdaptApi.scheduler().runEntity(player, () -> settle(player, levelBefore, levels, perLevel), 1L);
    EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_BLOOD_OFFER,
        FxArgs.builder().entity("from", player.uuid()).integer("levels", levels).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.DAMAGE_INDICATOR, 6, 0, 0.3D, 0, 0.3D, 0.05D)
            .sound(Sounds.ENTITY_PLAYER_HURT, 0.6F, 0.7F));
    return Outcome.INSTANT;
  }

  /** Once the table took its levels, hands back up to {@code levels} of them and takes their health instead. */
  private void settle(PlayerRef player, int levelBefore, int levels, double perLevel) {
    int taken = Math.min(levels, levelBefore - player.level());
    double spare = player.health() - getConfig().healthKept;
    int paid = Math.min(taken, (int) Math.floor(spare / perLevel));
    if (!player.isOnline() || paid <= 0) {
      return;
    }
    player.giveExpLevels(paid);
    player.setHealth(player.health() - (paid * perLevel));
  }

  @ConfigDescription("Enchanting table levels are paid in health instead, never leaving you below one heart.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health paid for each level at levels 1, 2 and 3; 2 health is one heart.", impact = "Lower values make levels cheaper in health.")
    double[] healthPerLevelByLevel = {3D, 2.5D, 2D};
    @ConfigDoc(value = "Most levels one enchant pays in health at levels 1, 2 and 3.", impact = "Higher values pay more of each enchant in health.")
    int[] levelsByLevel = {3, 6, 10};
    @ConfigDoc(value = "Health always left after paying.", impact = "Higher values keep you safer.")
    double healthKept = 2D;
  }
}
