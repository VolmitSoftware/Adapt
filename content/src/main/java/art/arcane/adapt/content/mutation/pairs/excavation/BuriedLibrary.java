package art.arcane.adapt.content.mutation.pairs.excavation;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Enchanting, first ability: digging sand, gravel, mud or clay can turn up an enchanted book.
 * Standing in water or rain, as Mudlark counts it, doubles the chance.
 */
public final class BuriedLibrary extends PairAbility<BuriedLibrary.Config> {
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");

  public BuriedLibrary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bookshelf"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxBookLevelByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    double chance = getConfig().bookChance * (Digging.wet(player) ? 2D : 1D);
    if (Finds.rolls(e, chance, "sand", "red_sand", "gravel", "mud", "clay")) {
      fire(player, null, e.block().center(), Mutations.farmed(e.block()), e.block().center());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    if (at == null || getConfig().enchantments.isEmpty()) {
      return Outcome.MISSED;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    Id enchantment = Finds.pick(getConfig().enchantments);
    int cap = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
    int level = 1 + random.nextInt(Math.max(1, Math.min(cap, byLevel(getConfig().maxBookLevelByLevel, use.level()))));
    ItemRef book = AdaptApi.platform().host().items().create(ENCHANTED_BOOK, 1);
    book.setStoredEnchantment(enchantment, level);
    ExcavationFinds.surface(use.player(), at, book, null);
    cue(at, new FxCue(Id.adapt("excavation/rune_surface"), FxArgs.builder().flag("book", true).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
            .particle(Particles.ENCHANT, 14, 0, 0.2D, 0, 0.3D, 0.3D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_PLING, 0.6F, 1.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Uncover enchanted books in loose soil, twice as often in water or rain. Higher ranks can roll stronger books, up to the natural limit of each enchantment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a loose soft-ground dig turns up a book.", impact = "Higher values find more books.")
    double bookChance = 0.01D;
    @ConfigDoc(value = "Highest enchantment level a found book can carry at levels 1, 2 and 3.", impact = "Higher values find stronger books.")
    int[] maxBookLevelByLevel = {2, 3, 4};
    @ConfigDoc(value = "Enchantments a found book can carry.", impact = "Changes what books turn up.")
    List<String> enchantments = new ArrayList<>(List.of("efficiency", "unbreaking", "fortune", "protection",
        "sharpness", "power", "feather_falling", "respiration"));
  }
}
