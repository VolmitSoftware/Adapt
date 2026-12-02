package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Discovery leading Axes, third ability: Experimental Resistance spends your Bark Hide stacks before your
 * experience when it saves you.
 */
public final class HeartwoodWard extends ResistPayingAbility<HeartwoodWard.Config> {
  private static final double POINTS_PER_STACK = 4D;

  public HeartwoodWard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_wood"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, levelsPerStack(level), 1);
  }

  @Override
  protected boolean covers(PlayerRef player, int level, int levels) {
    int stacks = stacks(player);
    return stacks > 0 && player.level() >= Math.max(0, levels - (stacks * levelsPerStack(level)));
  }

  @Override
  protected boolean pay(PlayerRef player, int level, int levels) {
    int perStack = levelsPerStack(level);
    int spent = Math.min(stacks(player), (levels + perStack - 1) / perStack);
    if (spent <= 0 || !ResistCost.spendLevels(player, Math.max(0, levels - (spent * perStack)))) {
      return false;
    }
    player.setAbsorption(Math.max(0D, player.absorption() - (spent * POINTS_PER_STACK)));
    int plates = spent;
    cue(player, new FxCue(DiscoveryDeclarations.CUE_BARK_SHIELD, FxArgs.builder().integer("plates", 8 * plates).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("oak_wood"))),
                8 * plates, 0.3D, 0.6D, 0.3D, 0.02D, 0D));
    return true;
  }

  /** The Bark Hide stacks the player holds: whole stacks of absorption Bark Hide's ceiling still allows. */
  static int stacks(LivingRef player) {
    AttributeMod ceiling = player.modifier(Attributes.MAX_ABSORPTION,
        AdaptAttributeService.get().modifierKey(AxeBarkHide.ID.toString(), "bark"));
    if (ceiling == null || ceiling.amount() <= 0D) {
      return 0;
    }
    return (int) Math.floor(Math.min(ceiling.amount(), player.absorption()) / POINTS_PER_STACK);
  }

  int levelsPerStack(int level) {
    return Math.max(1, byLevel(getConfig().levelsPerStackByLevel, level));
  }

  @ConfigDescription("Experimental Resistance spends your Bark Hide stacks before your experience when it saves you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels of the save's price one Bark Hide stack covers at levels 1, 2 and 3.", impact = "Higher values let fewer stacks pay a save.")
    int[] levelsPerStackByLevel = {2, 3, 4};
  }
}
