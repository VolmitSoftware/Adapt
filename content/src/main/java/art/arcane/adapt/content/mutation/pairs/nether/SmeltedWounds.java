package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Nether leading Crafting, third ability: when Blaze Leech fires, the heat smelts a few raw ores in your inventory. */
public final class SmeltedWounds extends LeechAbility<SmeltedWounds.Config> {
  private static final Map<Id, Id> SMELTS = Map.of(
      Id.minecraft("raw_iron"), Id.minecraft("iron_ingot"),
      Id.minecraft("raw_gold"), Id.minecraft("gold_ingot"),
      Id.minecraft("raw_copper"), Id.minecraft("copper_ingot"));

  public SmeltedWounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int left = byLevel(getConfig().itemsByLevel, use.level());
    int smelted = 0;
    for (Map.Entry<Id, Id> smelt : SMELTS.entrySet()) {
      if (left <= 0) {
        break;
      }
      int taken = player.inventory().removeItem(smelt.getKey(), left);
      if (taken > 0) {
        NetherKit.give(player, NetherKit.item(smelt.getValue(), taken));
        left -= taken;
        smelted += taken;
      }
    }
    if (smelted <= 0) {
      return Outcome.MISSED;
    }
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.SMELT_WOUND, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.FLAME, 6, 0.4D)
        .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.6F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blaze Leech procs smelt a few raw ores in your inventory into ingots.")
  public static class Config extends LeechAbility.Config {
    @ConfigDoc(value = "Raw ores smelted per proc, at levels 1, 2 and 3.", impact = "Higher values smelt more at once.")
    int[] itemsByLevel = {1, 2, 3};
  }
}
