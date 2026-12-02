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
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Enchanting leading Unarmed, second ability: the Thorns on your armor also bites what you punch, at a lower level. */
public final class ThornyKnuckles extends PairAbility<ThornyKnuckles.Config> {
  private static final Id THORNS = Id.minecraft("thorns");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  public ThornyKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maximumThornsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !player.inventory().mainHand().isEmpty() || thorns(player) <= 0) {
      return;
    }
    fire(player, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    int thorns = Math.min(byLevel(getConfig().maximumThornsByLevel, use.level()), thorns(use.player()));
    if (e == null || thorns <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + (thorns * getConfig().damagePerLevel));
    EnchantingCues.play(this, e.entity().location().add(0, 1D, 0), EnchantingDeclarations.CUE_THORN_BURST,
        FxArgs.builder().id("p", AdaptParticles.GLYPH.type()).id("fog", AdaptParticles.GLYPH.type()).integer("fogCount", 0)
            .integer("count", 4 + thorns).color("tint", Rgb.of(0x9DD94A)).build(), FxPriority.COMBAT, use.player(), (FxEmitter fx) -> fx.particle(Particles.CRIT, 4, 0, 0.3D, 0, 0.2D, 0.05D));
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

  @ConfigDescription("The Thorns on your armor also bites what you punch with a bare hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest Thorns level a punch uses at levels 1, 2 and 3.", impact = "Higher values make punches bite harder.")
    int[] maximumThornsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Damage each Thorns level adds to a punch.", impact = "Higher values make punches hit harder.")
    double damagePerLevel = 1D;
  }
}
