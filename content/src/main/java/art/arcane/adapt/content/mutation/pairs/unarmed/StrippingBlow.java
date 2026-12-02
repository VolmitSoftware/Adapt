package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Unarmed leading Enchanting, first ability: a disarmed enchanted item can drop its best enchantment as a book. */
public final class StrippingBlow extends DisarmAbility<StrippingBlow.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");

  public StrippingBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped) {
    if (dropped != null && !dropped.item().enchantments().isEmpty()) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim), dropped);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef dropped = context(ItemEntityRef.class);
    if (dropped == null || !dropped.isValid()
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef plain = dropped.item().copy();
    Id best = null;
    int bestLevel = 0;
    for (Map.Entry<Id, Integer> enchantment : plain.enchantments().entrySet()) {
      if (enchantment.getValue() > bestLevel) {
        best = enchantment.getKey();
        bestLevel = enchantment.getValue();
      }
    }
    if (best == null) {
      return Outcome.MISSED;
    }
    plain.removeEnchantment(best);
    dropped.setItem(plain);
    ItemRef book = AdaptApi.platform().host().items().create(BOOK, 1);
    book.setStoredEnchantment(best, bestLevel);
    dropped.world().dropItemNaturally(dropped.location().position(), book);
    cue(dropped.location(), FxCue.of(UnarmedDeclarations.cue("stripping")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 16, 0.3D, 0.3D, 0.3D, 0.5D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A disarmed enchanted item can drop its highest enchantment as a book beside it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the best enchantment comes off as a book at levels 1, 2 and 3.", impact = "Higher values strip more often.")
    double[] chanceByLevel = {0.1D, 0.2D, 0.3D};
  }
}
