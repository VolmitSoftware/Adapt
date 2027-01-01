package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReactiveDamage;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading TragOul, third ability: the Thorns on your armor bites back harder when you are struck, and the
 * extra wear Thorns puts on that armor is spared.
 */
public final class ThornBinding extends PairAbility<ThornBinding.Config> {
  private static final Id THORNS = Id.minecraft("thorns");
  private static final Id THORNS_HIT = Id.minecraft("enchant.thorns.hit");
  /** Height of the wearer's chest above their feet, where the thorns are aimed from. */
  static final double WEARER_CHEST = 1.1D;
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  private final Map<UUID, Long> struck = new ConcurrentHashMap<>();

  public ThornBinding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cactus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerThornsByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (TragoulReactiveDamage.isActive() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || thorns(player) <= 0 || attacker(e) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef attacker = e == null ? null : attacker(e);
    PlayerRef player = use.player();
    int thorns = thorns(player);
    if (attacker == null || thorns <= 0) {
      return Outcome.MISSED;
    }
    struck.put(player.uuid(), System.currentTimeMillis());
    attacker.damage(thorns * byLevel(getConfig().damagePerThornsByLevel, use.level()), THORNS, player);
    Vec3 chest = player.location().position().add(0D, WEARER_CHEST, 0D);
    Vec3 contact = nearest(attacker.boundingBox(), chest);
    Vec3 dir = contact.subtract(chest);
    Vec3 in = dir.lengthSquared() < 1.0E-6D ? player.location().direction() : dir.normalize();
    EnchantingCues.play(this, player.location().withPosition(contact), EnchantingDeclarations.CUE_THORN_BINDING,
        FxArgs.builder().entity("wearer", player.uuid()).integer("thorns", thorns).vector("dir", in).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 4, 0, 0, 0, 0.15D, 0.1D)
            .particle(Particles.DAMAGE_INDICATOR, 3, 0, 0, 0, 0.15D, 0.05D)
            .sound(THORNS_HIT, 0.8F, 1F));
    Loc at = player.location().withPosition(contact);
    EnchantingPairKit.packMark(this, at, player, PackLook.SHARD, SkillMaterial.ENCHANTING_INK, new Vec3(0.25D, 0.25D, 0.25D),
        Quat.IDENTITY, 6);
    EnchantingPairKit.packMark(this, attacker.location().add(0D, 0.02D, 0D), player, PackLook.BLOOD_SMALL, SkillMaterial.TRAGOUL_BLOOD,
        new Vec3(0.4D, 0.4D, 0.4D), Quat.IDENTITY, 10);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    Long at = struck.get(e.player().uuid());
    ItemRef item = e.item();
    if (at == null || System.currentTimeMillis() - at > getConfig().wearWindowMillis || item.enchantmentLevel(THORNS) <= 0
        || e.damage() <= 1) {
      return;
    }
    e.setDamage(1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    struck.remove(e.player().uuid());
  }

  /** The point of {@code box} nearest {@code to}. */
  static Vec3 nearest(Box box, Vec3 to) {
    return new Vec3(Math.max(box.minX(), Math.min(box.maxX(), to.x())), Math.max(box.minY(), Math.min(box.maxY(), to.y())),
        Math.max(box.minZ(), Math.min(box.maxZ(), to.z())));
  }

  private static int thorns(PlayerRef player) {
    int total = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef worn = player.equipment(slot);
      total += worn == null ? 0 : worn.enchantmentLevel(THORNS);
    }
    return total;
  }

  private static LivingRef attacker(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter && !(shooter instanceof PlayerRef) ? shooter : null;
    }
    return e.damager() instanceof LivingRef living && !living.uuid().equals(e.entity().uuid()) ? living : null;
  }

  @ConfigDescription("Thorns on your armor deals extra damage when you are struck and wears the armor less.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage for each Thorns level you wear, at levels 1, 2 and 3.", impact = "Higher values punish attackers more.")
    double[] damagePerThornsByLevel = {0.75D, 1.25D, 1.75D};
    @ConfigDoc(value = "Milliseconds after a hit in which Thorns wear on armor is cut back to one point.", impact = "Higher values spare more wear.")
    long wearWindowMillis = 100L;
  }
}
