package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Enchanting leading Stealth, third ability: a mob that finds you and hits you while you are hidden takes your Thorns
 * at extra strength and goes blind for a moment.
 */
public final class ThornedShadow extends PairAbility<ThornedShadow.Config> {
  private static final Id THORNS = Id.minecraft("thorns");
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  public ThornedShadow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
    requires(StealthShadowmeld.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().thornsMultiplierByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().blindTicks * 50D, 0), 2);
  }

  // HIGH, before Umbral Form's HIGHEST damage handler lifts the veil this check reads.
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef attacker) || attacker instanceof PlayerRef
        || !EnchantingPairKit.melded(player) || getActiveLevel(player) <= 0 || thorns(player) <= 0) {
      return;
    }
    fire(player, null, attacker.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(e.damager() instanceof LivingRef attacker)) {
      return Outcome.MISSED;
    }
    attacker.damage(thorns(player) * getConfig().damagePerThorns * byLevel(getConfig().thornsMultiplierByLevel, use.level()), THORNS, player);
    attacker.addEffect(EffectInstance.of(BLINDNESS, getConfig().blindTicks, 0));
    EnchantingCues.play(this, attacker.location().add(0, 1D, 0), EnchantingDeclarations.CUE_THORN_BURST,
        FxArgs.builder().id("p", AdaptParticles.SHADE.type()).id("fog", AdaptParticles.SMOKE_VOLUME.type()).integer("fogCount", 6)
            .integer("count", 10).build(), FxPriority.COMBAT, player, (FxEmitter fx) -> fx.particle(Particles.SQUID_INK, 8, 0, 0.3D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private static int thorns(PlayerRef player) {
    int total = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef worn = player.equipment(slot);
      total += worn == null ? 0 : worn.enchantmentLevel(THORNS);
    }
    return total;
  }

  @ConfigDescription("A mob that hits you while you are hidden takes your Thorns at extra strength and goes blind.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage one Thorns level deals before the multiplier.", impact = "Higher values punish finders more.")
    double damagePerThorns = 1D;
    @ConfigDoc(value = "Thorns multiplier while hidden at levels 1, 2 and 3.", impact = "Higher values punish finders more.")
    double[] thornsMultiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks the finder stays blind.", impact = "Higher values give you longer to slip away.")
    int blindTicks = 40;
  }
}
