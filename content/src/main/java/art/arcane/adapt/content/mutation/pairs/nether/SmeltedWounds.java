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
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Nether leading Crafting, third ability: when Blaze Leech fires, the heat smelts a few raw ores in your inventory. */
public final class SmeltedWounds extends LeechAbility<SmeltedWounds.Config> {
  private static final Map<Id, Id> SMELTS = Map.of(
      Id.minecraft("raw_iron"), Id.minecraft("iron_ingot"),
      Id.minecraft("raw_gold"), Id.minecraft("gold_ingot"),
      Id.minecraft("raw_copper"), Id.minecraft("copper_ingot"));

  private static final Id ABSORPTION = Id.minecraft("absorption");

  public SmeltedWounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
    statLore(v, byLevel(getConfig().guardTicksByLevel, level) / 20, 2);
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
    int ticks = byLevel(getConfig().guardTicksByLevel, use.level());
    int amplifier = Math.min(smelted, getConfig().maxGuardTiers) - 1;
    EffectInstance current = player.effect(ABSORPTION);
    if (ticks > 0 && amplifier >= 0 && (current == null || current.amplifier() < amplifier
        || current.amplifier() == amplifier && !current.isInfinite() && current.durationTicks() < ticks)) {
      player.addEffect(EffectInstance.of(ABSORPTION, ticks, amplifier));
    }
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.SMELT_WOUND, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.FLAME, 6, 0.4D)
        .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.6F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blaze Leech smelts carried raw ores and grants a temporary layer of absorption for each ingot.")
  public static class Config extends LeechAbility.Config {
    @ConfigDoc(value = "Raw ores smelted per proc, at levels 1, 2 and 3.", impact = "Higher values smelt more at once.")
    int[] itemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Duration of the absorption from a batch of ingots, in ticks.", impact = "Longer durations give more time to use the shield.")
    int[] guardTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Most absorption tiers a batch grants.", impact = "Each tier adds two temporary hearts.")
    int maxGuardTiers = 3;
  }
}
