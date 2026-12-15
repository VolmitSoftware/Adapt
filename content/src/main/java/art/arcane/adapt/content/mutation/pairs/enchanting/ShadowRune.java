package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.OfferPicks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Enchanting leading Stealth, first ability: enchanting leggings while sneaking always offers Swift Sneak, and every
 * Swift Sneak level you wear makes you sneak faster.
 */
public final class ShadowRune extends PairAbility<ShadowRune.Config> {
  private static final Id SWIFT_SNEAK = Id.minecraft("swift_sneak");

  private static final Id MODIFIER = Id.adapt("enchanting_shadow_rune_sneak");

  private final OfferPicks picks = new OfferPicks();

  public ShadowRune(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_leggings"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedPerLevelByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    picks.clear(player);
    dropQuote(player);
    if (!player.isSneaking() || getActiveLevel(player) <= 0 || !ItemKinds.isLeggings(e.item()) || e.offers().isEmpty()) {
      return;
    }
    quote(player, null, e.table().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareItemEnchantEvent e = context(PrepareItemEnchantEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    List<EnchantOffer> offers = e.offers();
    for (int button = offers.size() - 1; button >= 0; button--) {
      EnchantOffer offer = offers.get(button);
      if (offer != null) {
        int level = Math.max(1, Math.min(3, (offer.cost() + 9) / 10));
        picks.pick(use.player(), button, offer, SWIFT_SNEAK, level);
        picks.commit(e);
        EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_SHADOW_OFFER, FxArgs.EMPTY, FxPriority.AMBIENT, use.player(),
            (FxEmitter fx) -> fx
                .particle(Particles.SMOKE, 1, 0, 0.4D, 0, 0.06D, 0.004D));
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EnchantItemEvent e) {
    picks.apply(e);
    spendQuote(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!player.hasAttribute(Attributes.SNEAKING_SPEED)) {
      return;
    }
    if (player.modifier(Attributes.SNEAKING_SPEED, MODIFIER) != null) {
      player.removeModifier(Attributes.SNEAKING_SPEED, MODIFIER);
    }
    int level = getActiveLevel(player);
    ItemRef legs = player.equipment(EquipmentSlot.LEGS);
    int swift = legs == null ? 0 : legs.enchantmentLevel(SWIFT_SNEAK);
    if (e.isSneaking() && level > 0 && swift > 0) {
      player.setTransientModifier(Attributes.SNEAKING_SPEED,
          new AttributeMod(MODIFIER, swift * byLevel(getConfig().speedPerLevelByLevel, level), AttributeOperation.ADD_MULTIPLIED_BASE));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    if (e.player().hasAttribute(Attributes.SNEAKING_SPEED)) {
      e.player().removeModifier(Attributes.SNEAKING_SPEED, MODIFIER);
    }
    picks.forget(e.player().uuid());
  }

  @ConfigDescription("Enchanting leggings while sneaking always offers Swift Sneak, and worn Swift Sneak speeds your sneaking.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sneak speed each worn Swift Sneak level adds at levels 1, 2 and 3.", impact = "Higher values sneak faster.")
    double[] speedPerLevelByLevel = {0.2D, 0.35D, 0.5D};
  }
}
