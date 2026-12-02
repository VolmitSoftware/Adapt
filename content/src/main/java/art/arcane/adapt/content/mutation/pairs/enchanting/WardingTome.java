package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Enchanting leading Blocking, third ability: sneaking with an enchanted book in your off hand and no shield raises
 * the book to take part of one hit, more for the Protection it stores.
 */
public final class WardingTome extends PairAbility<WardingTome.Config> {
  private static final Id PROTECTION = Id.minecraft("protection");

  public WardingTome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lectern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().baseReduction, 0), 1);
    statLore(v, Format.pc(getConfig().reductionPerProtection, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isSneaking() || e.damage() <= 0D || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, false, true) == null || BlockingShields.isShield(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int protection = player.inventory().offHand().storedEnchantments().getOrDefault(PROTECTION, 0);
    double reduction = Math.min(getConfig().maximumReduction, getConfig().baseReduction + (protection * getConfig().reductionPerProtection));
    e.setDamage(e.damage() * (1D - reduction));
    EnchantingCues.play(this, player.eyeLocation(), EnchantingDeclarations.CUE_PAGE_FLARE,
        FxArgs.builder().number("reduction", reduction).vector("direction", player.location().direction()).build(), FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 10, 0, 0, 0, 0.4D, 0.05D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.5F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sneak with an enchanted book in your off hand to raise it and take part of one hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit any raised book takes.", impact = "Higher values block more.")
    double baseReduction = 0.5D;
    @ConfigDoc(value = "Extra share of the hit for each Protection level stored in the book.", impact = "Higher values reward Protection books.")
    double reductionPerProtection = 0.1D;
    @ConfigDoc(value = "Largest share of a hit the book can take.", impact = "Higher values allow near full blocks.")
    double maximumReduction = 0.9D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
