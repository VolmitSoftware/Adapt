package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Enchanting, first ability: a creature in enchanted gear your pet kills drops part of Arcane Siphon's
 * experience as orbs and can drop one of its enchantments as a book.
 */
public final class PetSiphon extends PairAbility<PetSiphon.Config> {
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");

  public PetSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    requires(EnchantingArcaneSiphon.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().payoutByLevel, level), 0), 1);
    statLore(v, "1 / " + byLevel(getConfig().bookOneInByLevel, level), 2);
    statLore(v, byLevel(getConfig().guaranteedAtByLevel, level), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0
        || PetEvents.level(EnchantingArcaneSiphon.ID, owner) <= 0) {
      return;
    }
    fire(owner, e.entity(), e.entity().location(), Mutations.farmed(owner, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> enchants = EnchantingArcaneSiphon.collectGearEnchants(e.entity());
    if (enchants.isEmpty()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int orbs = (int) Math.round(enchants.size() * getConfig().experiencePerEnchant * byLevel(getConfig().payoutByLevel, level));
    e.setDroppedExp(e.droppedExp() + orbs);
    int needed = Math.max(1, byLevel(getConfig().guaranteedAtByLevel, level));
    if (enchants.size() >= needed
        || ThreadLocalRandom.current().nextInt(Math.max(1, byLevel(getConfig().bookOneInByLevel, level))) == 0) {
      e.drops().add(book(enchants));
    }
    Loc corpse = e.entity().location().add(0, 1, 0);
    LivingRef pet = PetEvents.killer(e);
    Loc toward = pet != null ? pet.location().add(0, pet.height() * 0.6D, 0) : e.entity().location().add(0, 0.2D, 0);
    GuardFx.cue(this, corpse, TamingDeclarations.CUE_GLYPH_LIFT, PetFx.span(corpse, toward),
        FxPriority.COMBAT, use.player(), (FxEmitter fx) -> fx.burst(Particles.ENCHANT, 12, 0.5D));
    return Outcome.INSTANT;
  }

  private static ItemRef book(Map<Id, Integer> enchants) {
    Map.Entry<Id, Integer> picked = enchants.entrySet().stream()
        .max(Map.Entry.<Id, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).orElseThrow();
    ItemRef book = AdaptApi.platform().host().items().create(ENCHANTED_BOOK);
    book.setStoredEnchantment(picked.getKey(), Math.max(1, picked.getValue()));
    return book;
  }

  @ConfigDescription("Pets recover the strongest enchantment as a book on well-enchanted kills and earn Arcane Siphon experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the siphoned experience paid at levels 1, 2 and 3.", impact = "Higher values drop more experience per pet kill.")
    double[] payoutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Experience points dropped per enchantment on the victim's gear at the full payout.", impact = "Higher values drop more experience per pet kill.")
    double experiencePerEnchant = 3D;
    @ConfigDoc(value = "One kill in this many drops an enchanted book, at levels 1, 2 and 3.", impact = "Lower values drop books more often.")
    int[] bookOneInByLevel = {20, 15, 10};
    @ConfigDoc(value = "Different enchantments on a victim needed for one guaranteed book.", impact = "Lower values recover the strongest enchantment more often.")
    int[] guaranteedAtByLevel = {4, 3, 2};
  }
}
