package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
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
 * Taming leading Crafting, third ability: a pet in Masterwork armor that takes a shot for you through Guardian Instinct
 * spends armor durability instead of its own health.
 */
public final class ArmoredInterception extends PairAbility<ArmoredInterception.Config> {
  private static final int DENT_TICKS = 100;
  public ArmoredInterception(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_horse_armor"));
    requires(BloodBond.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().durabilityByLevel, level), 1);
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
    if (e == null || pet == null || !masterwork(pet.equipment(EquipmentSlot.BODY))) {
      return Outcome.MISSED;
    }
    pet.heal(PetEvents.interceptDamage(e.finalDamage()));
    pet.damageEquipment(EquipmentSlot.BODY, byLevel(getConfig().durabilityByLevel, use.level()));
    GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_DENT).forTicks(DENT_TICKS));
    cue(pet.location().add(0, 0.6D, 0), new FxCue(TamingDeclarations.CUE_ARMOR_GLANCE, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean masterwork(ItemRef armor) {
    return armor != null && !armor.isEmpty() && armor.data().get(CraftingMasterwork.MASTERWORK_KEY) != null;
  }

  @ConfigDescription("A pet in Masterwork armor spends armor durability instead of health on a shot it takes for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor durability spent per shot at levels 1, 2 and 3.", impact = "Lower values make the armor last longer.")
    int[] durabilityByLevel = {10, 8, 6};
  }
}
