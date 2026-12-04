package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Enchanting, first ability: killing a mob on your blood trail that wears enchanted gear can siphon
 * one of its enchantments into a book, as Arcane Siphon does.
 */
public final class EnchantedQuarry extends PairAbility<EnchantedQuarry.Config> {
  public EnchantedQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_block"));
    requires(EnchantingArcaneSiphon.ID, StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bookChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer != null && !(victim instanceof PlayerRef) && getActiveLevel(killer) > 0
        && HunterKit.level(killer, EnchantingArcaneSiphon.ID) > 0 && HunterKit.trailed(killer, victim)
        && !HunterKit.gearEnchantments(victim).isEmpty()) {
      fire(killer, victim, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().bookChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> runes = new ArrayList<>(HunterKit.gearEnchantments(e.entity()).entrySet());
    if (runes.isEmpty()) {
      return Outcome.MISSED;
    }
    Map.Entry<Id, Integer> rune = runes.get(ThreadLocalRandom.current().nextInt(runes.size()));
    ItemRef book = AdaptApi.platform().host().items().create(Id.minecraft("enchanted_book"));
    book.setStoredEnchantment(rune.getKey(), rune.getValue());
    e.drops().add(book);
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), new FxCue(HunterPairCues.ENCHANTED_QUARRY, FxArgs.builder().vector("to", use.player().eyeLocation().add(0D, -0.5D, 0D).position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Killing a trailed mob in enchanted gear can drop one of its enchantments as a book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the book at levels 1, 2 and 3.", impact = "Higher values siphon more enchantments.")
    double[] bookChanceByLevel = {0.5D, 0.75D, 1D};
  }
}
