package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Excavation, first ability: your pickaxe digs dirt, sand, gravel and clay near shovel speed, and
 * with Gravekeeper those digs still turn up bones, treasure and bonus drops.
 */
public final class PickAndSieve extends PairAbility<PickAndSieve.Config> {
  private static final Id GRAVEKEEPER = Id.adapt("excavation/upgrade/gravekeeper");
  private static final String SLOT = "pick-and-sieve";
  private final ExcavationLoot treasure = new ExcavationLoot();
  private final ExcavationLoot bones = new ExcavationLoot();
  private final DigSpeed speed = new DigSpeed(this, SLOT, playerState());

  public PickAndSieve(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
    requires(GRAVEKEEPER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shovelShareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!soft(e.block().type())) {
      speed.end(player);
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    double share = byLevel(getConfig().shovelShareByLevel, level);
    double bonus = (pickaxeSpeed(player.inventory().mainHand().type()) * share) - 1D;
    if (bonus > 0D) {
      speed.apply(player, bonus, 40L);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (getActiveLevel(player) <= 0 || !soft(block.type()) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || PickaxeSignals.active(GRAVEKEEPER, player) == null) {
      return;
    }
    fire(player, null, block.center(), Mutations.farmed(block), block.type());
  }

  @Override
  public Outcome run(BlockUse use) {
    Id type = context(Id.class);
    Loc center = use.at();
    Adaptation<?> gravekeeper = PickaxeSignals.active(GRAVEKEEPER, use.player());
    if (type == null || center == null || gravekeeper == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int finds = 0;
    if (ExcavationFinds.isTreasureBlock(type) && random.nextDouble() < getConfig().treasureChance) {
      ExcavationLoot.Roll roll = treasure.roll(ExcavationFinds.TREASURE_TABLE, random);
      if (roll != null) {
        ExcavationFinds.unearthTreasure(this, player, center, roll);
        finds++;
      }
    }
    if (ExcavationFinds.isGraveSoil(type) && random.nextDouble() < getConfig().boneChance) {
      ExcavationLoot.Roll roll = bones.roll(ExcavationFinds.BONE_TABLE, random);
      if (roll != null) {
        ExcavationFinds.unearthBones(this, player, center, roll);
        finds++;
      }
    }
    if (ExcavationFinds.isMudlarkBlock(type) && random.nextDouble() < getConfig().bonusChance) {
      ExcavationFinds.dropMudlarkBonus(this, player, center, ExcavationFinds.mudlarkBonus(type));
      finds++;
    }
    if (finds > 0) {
      cue(center, new FxCue(PickaxesDeclarations.CUE_SIEVE_PUFF, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC,
          player,
          (FxEmitter fallback) -> {
          });
    }
    return finds > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  static boolean soft(Id type) {
    return ExcavationFinds.isTreasureBlock(type) || ExcavationFinds.isGraveSoil(type) || ExcavationFinds.isMudlarkBlock(type);
  }

  /** The vanilla mining speed of the pickaxe tier, against a bare hand's 1. */
  static double pickaxeSpeed(Id pickaxe) {
    return switch (pickaxe.path()) {
      case "wooden_pickaxe" -> 2D;
      case "stone_pickaxe" -> 4D;
      case "copper_pickaxe" -> 5D;
      case "iron_pickaxe" -> 6D;
      case "diamond_pickaxe" -> 8D;
      case "netherite_pickaxe" -> 9D;
      case "golden_pickaxe" -> 12D;
      default -> 4D;
    };
  }

  @ConfigDescription("Your pickaxe digs soft ground near shovel speed and Gravekeeper still finds things in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of shovel speed the pickaxe reaches on soft ground at levels 1, 2 and 3.", impact = "Higher values dig soft ground faster.")
    double[] shovelShareByLevel = {0.70D, 0.85D, 1D};
    @ConfigDoc(value = "Chance a sand, gravel, mud or clay dig turns up treasure.", impact = "Higher values find treasure more often.")
    double treasureChance = 0.05D;
    @ConfigDoc(value = "Chance an earthen dig turns up bone loot.", impact = "Higher values find bones more often.")
    double boneChance = 0.05D;
    @ConfigDoc(value = "Chance a clay, mud or soul block dig gives a bonus drop.", impact = "Higher values give bonus drops more often.")
    double bonusChance = 0.15D;
  }
}
