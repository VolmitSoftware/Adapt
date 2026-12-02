package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Enchanting, first ability: a catch can be a book holding an enchantment from your rod. */
public final class DeepTome extends PairAbility<DeepTome.Config> {
  private static final Id ROD = Id.minecraft("fishing_rod");
  private static final Id BOOK = Id.minecraft("enchanted_book");

  public DeepTome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, "+" + byLevel(getConfig().extraLevelsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || getActiveLevel(player) <= 0 || rod(player) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef rod = rod(player);
    if (rod == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> enchantments = new ArrayList<>(rod.enchantments().entrySet());
    Map.Entry<Id, Integer> picked = enchantments.get(ThreadLocalRandom.current().nextInt(enchantments.size()));
    ItemRef book = SeaborneKit.item(BOOK, 1);
    book.setStoredEnchantment(picked.getKey(), picked.getValue() + byLevel(getConfig().extraLevelsByLevel, use.level()));
    SeaborneKit.giveCatch(player, book);
        PlayerFishEvent fished = context(PlayerFishEvent.class);
    AxeFidelity.cue(this, fished == null ? player.location() : fished.hook().location(),
        SeaborneDeclarations.Cues.CATCH_FLY,
        FxArgs.builder().integer("kind", 2).entity("target", player.uuid()).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0D, 0.5D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.ENCHANT, 16, 0D, 0.5D, 0D, 0.5D, 0.5D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  private static ItemRef rod(PlayerRef player) {
    for (ItemRef held : List.of(player.inventory().mainHand(), player.inventory().offHand())) {
      if ((ROD.equals(held.type()) || SeaborneKit.TRIDENT.equals(held.type())) && !held.enchantments().isEmpty()) {
        return held;
      }
    }
    return null;
  }

  @ConfigDescription("A catch can be an enchanted book holding one enchantment already on your rod or trident, one level higher at the top level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a catch brings up a book at levels 1, 2 and 3.", impact = "Higher values give books more often.")
    double[] chanceByLevel = {0.05D, 0.1D, 0.15D};
    @ConfigDoc(value = "Levels the book holds above your rod's enchantment at levels 1, 2 and 3.", impact = "Higher values give stronger books.")
    int[] extraLevelsByLevel = {0, 0, 1};
  }
}
