package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Enchanting, second ability: a clean kill of big or elite game can leave an enchanted book made for
 * that kind of quarry: Smite for the undead, Bane of Arthropods for spiders, Impaling for sea beasts, Sharpness
 * otherwise. Elite game rolls at a share of the chance and caps the book level, so nether runs do not outpace a table.
 */
public final class TrophyTome extends PairAbility<TrophyTome.Config> {
  private static final Set<String> ARTHROPODS = Set.of("spider", "cave_spider", "silverfish", "endermite", "bee");
  private static final Set<String> SEA = Set.of("elder_guardian", "guardian", "drowned", "squid", "glow_squid", "dolphin");

  public TrophyTome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
    requires(StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, bookLevel(level), 2);
  }

  private static int bookLevel(int level) {
    return Math.max(1, Math.min(3, level));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer != null && getActiveLevel(killer) > 0 && HunterBigGameHunter.isHuntedGame(victim)
        && !victim.has(EntityTrait.GOLEM) && HunterKit.cleanKill(e, killer)) {
      fire(killer, victim, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    boolean big = HunterBigGameHunter.isLargeQuarry(e.entity());
    double chance = byLevel(getConfig().chanceByLevel, use.level()) * (big ? 1D : getConfig().eliteChanceShare);
    if (ThreadLocalRandom.current().nextDouble() >= chance) {
      return Outcome.MISSED;
    }
    int bookLevel = big ? bookLevel(use.level()) : Math.min(getConfig().eliteMaxBookLevel, bookLevel(use.level()));
    ItemRef book = AdaptApi.platform().host().items().create(Id.minecraft("enchanted_book"));
    book.setStoredEnchantment(enchantment(e.entity()), bookLevel);
    e.drops().add(book);
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), FxCue.of(HunterPairCues.TROPHY_TOME), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  static Id enchantment(LivingRef quarry) {
    String type = quarry.type().path();
    if (quarry.has(EntityTrait.UNDEAD) || type.equals("wither")) {
      return Id.minecraft("smite");
    }
    if (ARTHROPODS.contains(type)) {
      return Id.minecraft("bane_of_arthropods");
    }
    return SEA.contains(type) ? Id.minecraft("impaling") : Id.minecraft("sharpness");
  }

  @ConfigDescription("Clean kills of big or elite game can leave an enchanted book made for that kind of quarry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the book from big game at levels 1, 2 and 3.", impact = "Higher values leave more books.")
    double[] chanceByLevel = {0.35D, 0.6D, 0.85D};
    @ConfigDoc(value = "Share of that chance an elite kill, such as a hoglin or ghast, rolls at.", impact = "Higher values leave more books from elite game.")
    double eliteChanceShare = 0.5D;
    @ConfigDoc(value = "Highest book level an elite kill leaves.", impact = "Higher values let elite game leave stronger books.")
    int eliteMaxBookLevel = 2;
  }
}
