package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTreasureHunter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Axes leading Excavation, first ability: felling a tree with Timberfall tears up the soil under the stump into your
 * inventory, and each felled tree rolls Treasure Hunter once on what it lifted.
 */
public final class StumpPuller extends PairAbility<StumpPuller.Config> {
  private static final Id AIR = Id.minecraft("air");
  private final ExcavationLoot loot = new ExcavationLoot();

  public StumpPuller(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().treasureShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (e.protectionProbe() || !Timberfall.fells(origin) || !AxeFelling.isWood(origin.type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, origin.location(), Mutations.farmed(origin), origin);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef origin = context(BlockRef.class);
    if (origin == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef tool = player.inventory().mainHand();
    int lifted = 0;
    for (int depth = 1; depth <= byLevel(getConfig().depthByLevel, use.level()); depth++) {
      BlockRef soil = origin.relative(0, -depth, 0);
      if (!ExcavationSoftFall.isSoftGround(soil.type()) || !canBlockBreak(player, soil.location())) {
        break;
      }
      Id material = soil.type();
      if (!ProtectionProbes.attemptBlockBreakProbe(player, soil) || !material.equals(soil.type())) {
        break;
      }
      List<ItemRef> drops = soil.drops(tool, player);
      soil.setType(AIR, true);
      if (material.equals(soil.type())) {
        break;
      }
      for (ItemRef drop : drops) {
        AxeFidelity.flyIn(drop, soil.center(), player);
        give(player, drop);
      }
      lifted++;
    }
    if (lifted == 0) {
      return Outcome.MISSED;
    }
    AxesKit.cue(this, origin.center(), AxesDeclarations.CUE_STUMP_LIFT, FxArgs.builder().number("depth", lifted).build(),
        FxPriority.GAMEPLAY, player, () -> {
        });
    roll(player, use.level());
    return Outcome.INSTANT;
  }

  private void roll(PlayerRef player, int level) {
    ExcavationTreasureHunter hunter = owned(ExcavationTreasureHunter.ID, ExcavationTreasureHunter.class);
    double chance = (hunter == null || !hunter.isEnabled() ? getConfig().treasureChance
        : hunter.getTreasureChance(Math.max(1, AxesKit.level(player, hunter)))) * byLevel(getConfig().treasureShareByLevel, level);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() >= chance) {
      return;
    }
    ExcavationLoot.Roll found = loot.roll(ExcavationFinds.TREASURE_TABLE, random);
    if (found != null && AdaptApi.platform().host().items().isItem(found.material())) {
      give(player, AdaptApi.platform().host().items().create(found.material(), Math.max(1, found.amount())));
    }
  }

  private static void give(PlayerRef player, ItemRef item) {
    for (ItemRef left : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  @ConfigDescription("Felling a tree with Timberfall lifts the soil under the stump into your inventory with a treasure roll.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of soil lifted under the stump at levels 1, 2 and 3.", impact = "Higher values clear deeper roots.")
    int[] depthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of Treasure Hunter's chance each felled tree rolls with, at levels 1, 2 and 3.", impact = "Higher values find treasure more often.")
    double[] treasureShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Treasure chance used when Treasure Hunter is not registered.", impact = "Higher values find treasure more often.")
    double treasureChance = 0.1D;
  }
}
