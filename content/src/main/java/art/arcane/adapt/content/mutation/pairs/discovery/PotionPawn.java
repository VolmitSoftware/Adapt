package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Discovery leading Brewing, second ability: Experimental Resistance drinks a healing or regeneration potion from
 * your inventory when it saves you, and takes fewer levels for it.
 */
public final class PotionPawn extends ResistPayingAbility<PotionPawn.Config> {
  private static final Id POTION = Id.minecraft("potion");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Set<Id> HEALING = Set.of(Id.minecraft("healing"), Id.minecraft("strong_healing"));
  private static final Set<Id> REGENERATING = Set.of(Id.minecraft("regeneration"), Id.minecraft("long_regeneration"),
      Id.minecraft("strong_regeneration"));

  public PotionPawn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, fewerLevels(level), 1);
  }

  @Override
  protected boolean covers(PlayerRef player, int level, int levels) {
    return potionSlot(player) >= 0 && player.level() >= Math.max(0, levels - fewerLevels(level));
  }

  @Override
  protected boolean pay(PlayerRef player, int level, int levels) {
    int slot = potionSlot(player);
    if (slot < 0 || !ResistCost.spendLevels(player, Math.max(0, levels - fewerLevels(level)))) {
      return false;
    }
    ItemRef potion = player.inventory().item(slot);
    Id base = potion.potionContents().map(PotionContents::potion).orElse(null);
    if (potion.amount() > 1) {
      potion.setAmount(potion.amount() - 1);
      player.inventory().setItem(slot, potion);
      PairFinds.give(player, PairFinds.item("glass_bottle", 1));
    } else {
      player.inventory().setItem(slot, PairFinds.item("glass_bottle", 1));
    }
    if (HEALING.contains(base)) {
      player.heal(Id.minecraft("strong_healing").equals(base) ? 8D : 4D);
    } else {
      player.addEffect(EffectInstance.of(REGENERATION, Id.minecraft("long_regeneration").equals(base) ? 1800 : 900,
          Id.minecraft("strong_regeneration").equals(base) ? 1 : 0));
    }
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("discovery/potion_pawn"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .burst(Particles.HEART, 6, 0.4D));
    return true;
  }

  /** The inventory slot of the first plain healing or regeneration potion, or -1. */
  static int potionSlot(PlayerRef player) {
    List<ItemRef> contents = player.inventory().contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (item == null || item.isEmpty() || !POTION.equals(item.type())) {
        continue;
      }
      Optional<PotionContents> potion = item.potionContents();
      Id base = potion.map(PotionContents::potion).orElse(null);
      if (HEALING.contains(base) || REGENERATING.contains(base)) {
        return slot;
      }
    }
    return -1;
  }

  int fewerLevels(int level) {
    return Math.max(0, byLevel(getConfig().fewerLevelsByLevel, level));
  }

  @ConfigDescription("Experimental Resistance drinks a healing or regeneration potion when it saves you and takes fewer levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels taken off the save's price for the potion, at levels 1, 2 and 3.", impact = "Higher values make a potion save cheaper.")
    int[] fewerLevelsByLevel = {1, 2, 3};
  }
}
