package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTurtlesMiningSpeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/** Seaborne leading Pickaxe, second ability: Deep Core's deepslate speed stacks with Turtle Miner underwater. */
public final class DeepWaterCore extends PairAbility<DeepWaterCore.Config> {
  private static final String SLOT = "deep-water-core";
  private static final Set<Id> DEEPSLATE = Set.of(Id.minecraft("deepslate"), Id.minecraft("cobbled_deepslate"),
      Id.minecraft("polished_deepslate"), Id.minecraft("deepslate_bricks"), Id.minecraft("deepslate_tiles"),
      Id.minecraft("deepslate_coal_ore"), Id.minecraft("deepslate_copper_ore"), Id.minecraft("deepslate_iron_ore"),
      Id.minecraft("deepslate_gold_ore"), Id.minecraft("deepslate_redstone_ore"), Id.minecraft("deepslate_lapis_ore"),
      Id.minecraft("deepslate_diamond_ore"), Id.minecraft("deepslate_emerald_ore"));

  public DeepWaterCore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    requires(SeaborneTurtlesMiningSpeed.ID, PickaxeDeepCore.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isInWater() || !DEEPSLATE.contains(e.block().type()) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || SeaborneKit.level(player, SeaborneTurtlesMiningSpeed.ID) <= 0 || SeaborneKit.level(player, PickaxeDeepCore.ID) <= 0
        || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED,
        getConfig().coreBonus * byLevel(getConfig().shareByLevel, level), AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().boostTicks);
    Loc centre = e.block().center();
    Vec3 towardMiner = player.eyeLocation().position().subtract(centre.position()).normalize();
    fx(centre.add(towardMiner.multiply(0.9D)), FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
        .burst(Particles.BUBBLE, 4, 0.1D);
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Deep Core's speed on deepslate also counts underwater, stacked with Turtle Miner, so a flooded deepslate cave mines as fast as a dry one.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra block break speed of full Deep Core on deepslate underwater, as a share of base speed.", impact = "Higher values mine flooded deepslate faster.")
    double coreBonus = 1D;
    @ConfigDoc(value = "Share of Deep Core's speed you keep underwater at levels 1, 2 and 3.", impact = "Higher values mine flooded deepslate faster.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks each boost lasts after a swing.", impact = "Higher values keep the boost between swings.")
    int boostTicks = 40;
  }
}
