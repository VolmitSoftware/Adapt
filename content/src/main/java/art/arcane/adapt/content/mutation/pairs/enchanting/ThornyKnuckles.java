package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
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
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

/** Enchanting leading Unarmed, second ability: the Thorns on your armor also bites what you punch, at a lower level. */
public final class ThornyKnuckles extends PairAbility<ThornyKnuckles.Config> {
  private static final Id THORNS = Id.minecraft("thorns");
  private static final ParticleSpec ENCHANTED_HIT = ParticleSpec.of(Id.minecraft("enchanted_hit"));
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  public ThornyKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maximumThornsByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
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
    PlayerRef player = use.player();
    Loc contact = FxAnchors.contact(e.entity(), player.location());
    EnchantingPairKit.packMark(this, contact, player, PackLook.IMPACT, SkillMaterial.UNARMED_LINEN, new Vec3(0.5D, 0.5D, 0.5D),
        Quat.IDENTITY, 4);
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_THORNY_KNUCKLES,
        FxArgs.builder().integer("thorns", thorns).vector("punch", player.location().direction()).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 2, 0, 0, 0, 0.1D, 0.1D)
            .particle(ENCHANTED_HIT, 2, 0, 0, 0, 0.1D, 0.1D));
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
