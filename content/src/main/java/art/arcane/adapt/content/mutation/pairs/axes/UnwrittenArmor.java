package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Axes leading Enchanting, second ability: each Sunder stack on a target makes your axe ignore one level of the
 * Protection on its armor. Vanilla Protection takes 4% per level off a hit; the hit is raised to undo that share.
 */
public final class UnwrittenArmor extends PairAbility<UnwrittenArmor.Config> {
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET};

  public UnwrittenArmor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxIgnoredByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || protection(hit.target()) <= 0 || AxesKit.sunderStacks(hit.attacker(), hit.target()) <= 0) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    int protection = Math.min(getConfig().protectionCap, protection(target));
    int ignored = Math.min(protection, Math.min(byLevel(getConfig().maxIgnoredByLevel, use.level()),
        AxesKit.sunderStacks(use.player(), target)));
    if (ignored <= 0) {
      return Outcome.MISSED;
    }
    AxeFidelity.layer(target, AxesDeclarations.LAYER_UNWRITTEN, ignored, 60);
    AxesKit.cue(this, target, AxesDeclarations.CUE_GLINT_WIPE, FxArgs.EMPTY, FxPriority.COMBAT, use.player(), () -> {
    });
    double kept = 1D - (0.04D * protection);
    double weakened = 1D - (0.04D * (protection - ignored));
    e.setDamage(e.damage() * (weakened / kept));
    return Outcome.INSTANT;
  }

  /** Protection levels across the target's armor. */
  static int protection(LivingRef target) {
    int total = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = target.equipment(slot);
      if (piece != null && !piece.isEmpty()) {
        total += piece.enchantmentLevel(PROTECTION);
      }
    }
    return total;
  }

  @ConfigDescription("Each Sunder stack on a target makes your axe ignore one level of the Protection on its armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Protection levels ignored at levels 1, 2 and 3.", impact = "Higher values cut deeper through enchanted armor.")
    int[] maxIgnoredByLevel = {1, 2, 3};
    @ConfigDoc(value = "Protection levels that count at most, as vanilla caps the reduction.", impact = "Keep at 20 to match vanilla.")
    int protectionCap = 20;
  }
}
