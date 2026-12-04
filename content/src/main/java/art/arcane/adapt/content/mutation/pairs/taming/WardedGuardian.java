package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Taming leading Enchanting, third ability: a pet that takes a shot for you with Guardian Instinct uses your armor's
 * Protection levels to cut the damage it takes.
 */
public final class WardedGuardian extends PairAbility<WardedGuardian.Config> {
  public WardedGuardian(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
    requires(BloodBond.ID);
  }

  private static final Id PROTECTION = Id.minecraft("protection");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutPerLevelByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!PetEvents.intercepted(e) || getActiveLevel((PlayerRef) e.entity()) <= 0) {
      return;
    }
    LivingRef pet = PetEvents.interceptor((PlayerRef) e.entity());
    if (pet != null) {
      fire((PlayerRef) e.entity(), null, pet.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef pet = PetEvents.interceptor(use.player());
    int protection = protection(use.player());
    if (e == null || pet == null || protection <= 0) {
      return Outcome.MISSED;
    }
    double cut = Math.min(getConfig().maxCut, protection * byLevel(getConfig().cutPerLevelByLevel, use.level()));
    pet.heal(PetEvents.interceptDamage(e.finalDamage()) * cut);
    GuardFx.cue(this, pet, TamingDeclarations.CUE_WARD_GLYPH, GuardFx.args("protection", protection), FxPriority.COMBAT,
        use.player(), (FxEmitter fx) -> fx.burst(Particles.ENCHANT, 8, 0.4D));
    return Outcome.INSTANT;
  }

  private static int protection(PlayerRef player) {
    int total = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn != null && !worn.isEmpty()) {
        total += worn.enchantments().getOrDefault(PROTECTION, 0);
      }
    }
    return total;
  }

  @ConfigDescription("A pet taking a shot for you uses your armor's Protection to cut the damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the pet's damage cut per Protection level on your armor, at levels 1, 2 and 3.", impact = "Higher values protect the pet more.")
    double[] cutPerLevelByLevel = {0.02D, 0.03D, 0.04D};
    @ConfigDoc(value = "Largest share of the pet's damage the Protection cuts.", impact = "Higher values allow more protection.")
    double maxCut = 0.8D;
  }
}
