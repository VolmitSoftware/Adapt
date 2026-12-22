package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Nether, third ability: natural ancient debris drops netherite scrap and sometimes a second, nether
 * gold ore drops ingots at one per four nuggets, and nether quartz ore mines one Fortune level higher. Silk Touch and
 * placed blocks switch it off.
 */
public final class HellforgePick extends PairAbility<HellforgePick.Config> {
  static final Id DEBRIS = Id.minecraft("ancient_debris");
  static final Id GOLD_ORE = Id.minecraft("nether_gold_ore");
  static final Id QUARTZ_ORE = Id.minecraft("nether_quartz_ore");
  private static final Id SCRAP = Id.minecraft("netherite_scrap");
  private static final Id NUGGET = Id.minecraft("gold_nugget");
  private static final Id INGOT = Id.minecraft("gold_ingot");
  private static final Id QUARTZ = Id.minecraft("quartz");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final Id FORTUNE = Id.minecraft("fortune");
  private static final Id CRACKLE = Id.minecraft("block.blastfurnace.fire_crackle");

  public HellforgePick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_scrap"));
    requires(Hellwalker.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraScrapChanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  // Ahead of Motherlode's and Autosmelt's HIGHEST drop handling, so they see the forged drops.
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    Id ore = e.brokenState().type();
    ItemRef tool = player.inventory().mainHand();
    if (!(DEBRIS.equals(ore) || GOLD_ORE.equals(ore) || QUARTZ_ORE.equals(ore)) || e.items().isEmpty()
        || getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(tool) || tool.enchantments().containsKey(SILK_TOUCH)) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Id ore = e.brokenState().type();
    int amount;
    if (DEBRIS.equals(ore)) {
      amount = forgeDebris(e, use.level());
    } else if (GOLD_ORE.equals(ore)) {
      amount = forgeGold(e);
    } else {
      amount = forgeQuartz(e, player.inventory().mainHand());
    }
    if (amount <= 0) {
      return Outcome.MISSED;
    }
    cue(e.block().center(), new FxCue(PickaxesDeclarations.CUE_HELLFORGE_PICK, FxArgs.builder().id("block", ore)
            .integer("count", amount).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.FLAME, 6, 0D, 0.3D, 0D, 0.25D, 0.02D)
            .sound(CRACKLE, 0.5F, 1.0F));
    return Outcome.QUIET;
  }

  /** The debris block becomes one netherite scrap and, at the level's chance, a second; returns the scrap count. */
  private int forgeDebris(BlockDropItemEvent e, int level) {
    ItemEntityRef block = first(e, DEBRIS);
    if (block == null) {
      return 0;
    }
    int scrap = 1 + (ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().extraScrapChanceByLevel, level) ? 1 : 0);
    drop(e, DEBRIS, block, SCRAP, scrap);
    return scrap;
  }

  /** Gold nuggets become one ingot per four rolled, rounded up; returns the ingot count. */
  private int forgeGold(BlockDropItemEvent e) {
    int nuggets = count(e, NUGGET);
    ItemEntityRef first = first(e, NUGGET);
    if (nuggets <= 0 || first == null) {
      return 0;
    }
    int ingots = (nuggets + getConfig().nuggetsPerIngot - 1) / getConfig().nuggetsPerIngot;
    drop(e, NUGGET, first, INGOT, ingots);
    return ingots;
  }

  /** Quartz is rolled again at Fortune one level higher and kept when it beats the vanilla roll; returns the new count. */
  private int forgeQuartz(BlockDropItemEvent e, ItemRef tool) {
    ItemEntityRef first = first(e, QUARTZ);
    if (first == null) {
      return 0;
    }
    Config c = getConfig();
    int own = tool.enchantmentLevel(FORTUNE);
    int fortune = own > 0 ? EnchantBoost.virtualLevel(tool, FORTUNE, c.quartzFortuneBonus, c.fortuneCap)
        : Math.min(c.fortuneCap, c.quartzFortuneBonus);
    int rolled = 1 + Math.max(0, ThreadLocalRandom.current().nextInt(fortune + 2) - 1);
    int vanilla = count(e, QUARTZ);
    if (rolled <= vanilla) {
      return 0;
    }
    drop(e, QUARTZ, first, QUARTZ, rolled);
    return rolled;
  }

  private static @Nullable ItemEntityRef first(BlockDropItemEvent e, Id type) {
    for (ItemEntityRef item : e.items()) {
      if (type.equals(item.item().type())) {
        return item;
      }
    }
    return null;
  }

  private static int count(BlockDropItemEvent e, Id type) {
    int total = 0;
    for (ItemEntityRef item : e.items()) {
      if (type.equals(item.item().type())) {
        total += item.item().amount();
      }
    }
    return total;
  }

  /** Puts {@code amount} of {@code result} in {@code keep}'s place and removes every other drop of {@code from}. */
  private static void drop(BlockDropItemEvent e, Id from, ItemEntityRef keep, Id result, int amount) {
    Iterator<ItemEntityRef> iterator = new ArrayList<>(e.items()).iterator();
    while (iterator.hasNext()) {
      ItemEntityRef item = iterator.next();
      if (item != keep && from.equals(item.item().type())) {
        e.items().remove(item);
        item.remove();
      }
    }
    keep.setItem(AdaptApi.platform().host().items().create(result, amount));
  }

  @ConfigDescription("Natural ancient debris drops netherite scrap, sometimes two, nether gold ore drops ingots and nether quartz ore mines one Fortune level higher; Silk Touch turns it off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a second netherite scrap from one debris block at levels 1, 2 and 3.", impact = "Higher values give a second scrap more often.")
    double[] extraScrapChanceByLevel = {0.3D, 0.5D, 0.75D};
    @ConfigDoc(value = "Fortune levels nether quartz ore mines above the pickaxe's own.", impact = "Higher values drop more quartz per ore.")
    int quartzFortuneBonus = 1;
    @ConfigDoc(value = "Highest Fortune level the quartz roll is worked out at.", impact = "Higher values let enchanted pickaxes get more from quartz.")
    int fortuneCap = 4;
    @ConfigDoc(value = "Nuggets worth one ingot when nether gold ore drops are forged.", impact = "Lower values give more ingots per ore.")
    int nuggetsPerIngot = 4;
  }
}
