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
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading TragOul, third ability: the Thorns on your armor bites back harder when you are struck, and the
 * extra wear Thorns puts on that armor is spared.
 */
public final class ThornBinding extends PairAbility<ThornBinding.Config> {
  private static final Id THORNS = Id.minecraft("thorns");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  private final Map<UUID, Long> struck = new ConcurrentHashMap<>();

  public ThornBinding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cactus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerThornsByLevel, level), 1), 1);
  }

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
    EnchantingCues.play(this, attacker.location().add(0, 1D, 0), EnchantingDeclarations.CUE_THORN_BURST,
        FxArgs.builder().id("p", AdaptParticles.BONE_SHARD.type()).id("fog", AdaptParticles.GLYPH.type()).integer("fogCount", 0)
            .integer("count", 6 + thorns).color("tint", Rgb.of(0x5C8DF0)).build(), FxPriority.COMBAT, player, (FxEmitter fx) -> fx.particle(Particles.CRIT, 6, 0, 0.3D, 0, 0.3D, 0.05D));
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
    double[] damagePerThornsByLevel = {0.5D, 1D, 1.5D};
    @ConfigDoc(value = "Milliseconds after a hit in which Thorns wear on armor is cut back to one point.", impact = "Higher values spare more wear.")
    long wearWindowMillis = 100L;
  }
}
