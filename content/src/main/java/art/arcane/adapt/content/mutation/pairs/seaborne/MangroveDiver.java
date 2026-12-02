package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTurtlesMiningSpeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;

/** Seaborne leading Axes, third ability: Turtle Miner's speed covers axes on wood underwater, and the wood floats to you. */
public final class MangroveDiver extends PairAbility<MangroveDiver.Config> {
  private static final String SLOT = "mangrove-diver";
  private static final Set<Id> ROOTS = Set.of(Id.minecraft("mangrove_roots"), Id.minecraft("muddy_mangrove_roots"));

  public MangroveDiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mangrove_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isInWater() || !wood(e.block()) || !ItemKinds.isAxe(player.inventory().mainHand())
        || SeaborneKit.level(player, SeaborneTurtlesMiningSpeed.ID) <= 0 || !player.hasAttribute(Attributes.SUBMERGED_MINING_SPEED)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.SUBMERGED_MINING_SPEED,
        getConfig().fullBonus * byLevel(getConfig().shareByLevel, level), AttributeOperation.ADD_VALUE, getConfig().boostTicks);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!e.dropItems() || getActiveLevel(player) <= 0 || !player.isInWater() || !wood(e.block())
        || !ItemKinds.isAxe(player.inventory().mainHand())) {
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
    PlayerRef player = use.player();
    List<ItemRef> drops = e.block().drops(player.inventory().mainHand(), player);
    if (drops.isEmpty()) {
      return Outcome.MISSED;
    }
    e.setDropItems(false);
    for (ItemRef drop : drops) {
      for (ItemRef left : player.inventory().addItem(drop)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    cue(e.block().center(),
        new FxCue(SeaborneDeclarations.Cues.CATCH_FLY,
        FxArgs.builder().integer("kind", 5).entity("target", player.uuid()).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.BUBBLE, 6, 0D, 0D, 0D, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  private static boolean wood(BlockRef block) {
    return ItemKinds.isLog(block.type()) || ROOTS.contains(block.type()) || block.type().path().startsWith("mangrove_");
  }

  @ConfigDescription("Turtle Miner's underwater speed also works for an axe on logs, roots and mangrove, and wood cut underwater floats into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Turtle Miner's underwater bonus axes get on wood at levels 1, 2 and 3.", impact = "Higher values chop faster underwater.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Submerged mining speed of the full bonus; 0.8 cancels the underwater penalty.", impact = "Higher values chop faster underwater.")
    double fullBonus = 0.8D;
    @ConfigDoc(value = "Ticks each boost lasts after a swing.", impact = "Higher values keep the boost between swings.")
    int boostTicks = 40;
  }
}
