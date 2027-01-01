package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Enchanting leading Pickaxe, first ability: experience from ore you mine charges the enchanted book in your off hand. */
public final class OreFedEcho extends PairAbility<OreFedEcho.Config> {
  public OreFedEcho(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_ore"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().oreMultiplierByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.experience() <= 0 || getActiveLevel(player) <= 0 || !ItemKinds.isOre(e.block().state())
        || EnchantingPairKit.bookHand(player, false, true) == null) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent e = context(BlockBreakEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(e.experience() * getConfig().chargePerExperience
        * byLevel(getConfig().oreMultiplierByLevel, use.level()));
    PlayerRef player = use.player();
    if (!EnchantingPairKit.charge(player, Hand.OFF_HAND, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    Loc ore = use.center();
    Id block = e.block().type();
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_ORE_FEED, ore, player, Hand.OFF_HAND, null, null, null,
        EnchantingCues.FEED_LIFT, (FxArgs.Builder args) -> args.id("block", block).color("ore", oreTint(block)),
        EnchantingPairKit.feedFallback(ore, EnchantingPairKit.bookPoint(player, EnchantingPairKit.OFF_HAND_SLOT), (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(e.block().state()), 3, 0, 0, 0, 0.25D, 0.05D)));
    EnchantingPairKit.packMark(this, ore, player, PackLook.SHARD, oreTint(block), new Vec3(0.3D, 0.3D, 0.3D), Quat.IDENTITY, 6);
    EnchantingPairKit.packFeed(this, ore, player, Hand.OFF_HAND, EnchantingCues.FEED_LIFT);
    return Outcome.INSTANT;
  }

  /** The colour of a mined ore: Pickaxe's ore table, with the ores it has no entry for. */
  static Rgb oreTint(Id ore) {
    String name = ore.path();
    if (name.contains("coal")) {
      return Rgb.of(0x4A4A4A);
    }
    if (name.contains("quartz")) {
      return Rgb.of(0xEEE6DA);
    }
    if (name.contains("ancient_debris")) {
      return Rgb.of(0x8A5A44);
    }
    return PickaxeQuarrySense.oreColor(ore);
  }

  @ConfigDescription("Experience from ore you mine charges the enchanted book in your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of ore experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
    @ConfigDoc(value = "Multiplier on ore experience charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] oreMultiplierByLevel = {2D, 3D, 4D};
  }
}
