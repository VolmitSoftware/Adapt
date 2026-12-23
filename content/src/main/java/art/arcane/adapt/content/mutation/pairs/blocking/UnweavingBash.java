package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Enchanting, third ability: a landed bash unweaves the target's armor enchantments for a few
 * seconds, so Protection of every kind and Thorns do nothing, and cuts off an evoker's or illusioner's spell or a
 * witch's drink. A bashed vex is unmade. Items are never changed and no effect is removed.
 */
public final class UnweavingBash extends ShieldAbility<UnweavingBash.Config> {
  private static final Id VEX = Id.minecraft("vex");
  private static final Id WITCH = Id.minecraft("witch");
  private static final Id POTION = Id.minecraft("potion");
  private static final Id FANGS = Id.minecraft("evoker_fangs");
  private static final Set<Id> CASTERS = Set.of(Id.minecraft("evoker"), Id.minecraft("illusioner"), WITCH);
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final Set<DamageCause> UNPROTECTED = EnumSet.of(DamageCause.KILL, DamageCause.VOID, DamageCause.STARVATION,
      DamageCause.SUICIDE, DamageCause.WORLD_BORDER, DamageCause.CUSTOM);
  private static final Set<DamageCause> FIRE = EnumSet.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
      DamageCause.HOT_FLOOR, DamageCause.CAMPFIRE);
  private static final Set<DamageCause> BLAST = EnumSet.of(DamageCause.BLOCK_EXPLOSION, DamageCause.ENTITY_EXPLOSION);
  private static final double EPF_STEP = 0.04D;
  private static final int EPF_CAP = 20;
  private static final int SEARCH_STEPS = 50;

  private final Map<UUID, Long> unwoven = new ConcurrentHashMap<>();
  private final Map<UUID, Long> silenced = new ConcurrentHashMap<>();

  public UnweavingBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void unregister() {
    unwoven.clear();
    silenced.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(byLevel(c.suppressTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.duration(byLevel(c.playerSuppressTicksByLevel, level) * 50D, 1), 2);
    statLore(v, Format.duration(c.castBlockTicks * 50D, 0), 3);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    fire(striker, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !target.isValid() || target.isDead() || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    long now = now();
    if (VEX.equals(target.type())) {
      unweave(p, target, c.unmadeTicks, false, true);
      target.remove();
      return Outcome.QUIET;
    }
    int ticks = byLevel(target instanceof PlayerRef ? c.playerSuppressTicksByLevel : c.suppressTicksByLevel, use.level());
    unwoven.values().removeIf((Long until) -> until <= now);
    unwoven.put(target.uuid(), now + ticks);
    boolean cut = CASTERS.contains(target.type());
    if (cut) {
      silenced.values().removeIf((Long until) -> until <= now);
      silenced.put(target.uuid(), now + c.castBlockTicks);
      target.stopUsingItem();
      if (WITCH.equals(target.type())) {
        spill(target);
      }
    }
    unweave(p, target, ticks, cut, false);
    return Outcome.QUIET;
  }

  /** Whether {@code entity}'s armor enchantments are switched off now. */
  public boolean unwoven(EntityRef entity) {
    return active(unwoven, entity);
  }

  /** Whether {@code entity} may not cast a spell or drink a potion now. */
  public boolean silenced(EntityRef entity) {
    return active(silenced, entity);
  }

  /** Lands the hit on an unwoven creature as if its armor carried no protection enchantments. */
  @Handle(priority = EventPriority.HIGH)
  public void protection(EntityDamageEvent e) {
    if (e.isCancelled() || e.ignoreReductions() || e.damage() <= 0D || UNPROTECTED.contains(e.cause())
        || !(e.entity() instanceof LivingRef victim) || !unwoven(victim)) {
      return;
    }
    int epf = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = victim.equipment(slot);
      if (piece != null && !piece.isEmpty()) {
        epf += epf(piece, e.cause());
      }
    }
    if (epf > 0) {
      e.setDamage(raised(victim, e.damage(), 1D - Math.min(EPF_CAP, epf) * EPF_STEP));
    }
  }

  /** Thorns of an unwoven wearer, and the fangs of a silenced caster, do nothing. */
  @Handle(priority = EventPriority.HIGH)
  public void reflected(EntityDamageByEntityEvent e) {
    if (e.cause() == DamageCause.THORNS && (unwoven(e.damager()) || unwoven(e.causingEntity()))) {
      e.setCancelled(true);
    } else if (FANGS.equals(e.damager().type()) && silenced(e.causingEntity())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void cast(EntitySpellCastEvent e) {
    if (silenced(e.caster())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void summoned(CreatureSpawnEvent e) {
    if (e.reason() == CreatureSpawnEvent.Reason.SPELL && e.source() != null && silenced(e.source())) {
      e.setCancelled(true);
    }
  }

  /** A witch drinks on a count of her own that nothing can stop, so while she is silenced the potion leaves her hand. */
  private void spill(LivingRef witch) {
    if (!witch.isValid() || witch.isDead() || !silenced(witch)) {
      return;
    }
    if (POTION.equals(witch.equipment(EquipmentSlot.MAIN_HAND).type())) {
      witch.setEquipment(EquipmentSlot.MAIN_HAND, null);
    }
    AdaptApi.scheduler().runEntity(witch, () -> spill(witch), 1L);
  }

  /** The enchantment glint drains off the target's armor into dark motes. */
  private void unweave(PlayerRef p, LivingRef target, int ticks, boolean cut, boolean unmade) {
    GuardFx.cue(this, target, BlockingDeclarations.CUE_UNWEAVING_BASH, FxArgs.builder().number("height", target.height())
            .integer("ticks", ticks).flag("cut", cut).flag("unmade", unmade).build(), FxPriority.COMBAT, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.ENCHANT, 10, 0D, target.height() * 0.6D, 0D, 0.3D, 0.4D)
            .dustBurst(SkillMaterial.ENCHANTING_DARK_INK, 8, 0.35D, 0.8F)
            .particle(unmade ? Particles.POOF : Particles.SMOKE, unmade ? 8 : 3, 0D, target.height() * 0.5D, 0D, 0.2D, 0.02D)
            .sound(Sounds.BLOCK_BEACON_DEACTIVATE, 0.4F, 1.4F));
    GuardFx.packCard(this, target.location().add(0D, target.height() * 0.6D, 0D), p, PackLook.RUNE_RING,
        SkillMaterial.ENCHANTING_DARK_INK, Math.max(0.6D, target.width() * 1.4D), Quat.IDENTITY, getConfig().packTicks,
        (PlayerRef viewer) -> true);
  }

  /** The base damage that lands after armor as {@code damage} did, once protection keeps {@code kept} of it. */
  private static double raised(LivingRef victim, double damage, double kept) {
    if (kept <= 0D || kept >= 1D) {
      return damage;
    }
    double armor = victim.hasAttribute(Attributes.ARMOR) ? Math.max(0D, victim.attributeValue(Attributes.ARMOR)) : 0D;
    double toughness = victim.hasAttribute(Attributes.ARMOR_TOUGHNESS)
        ? Math.max(0D, victim.attributeValue(Attributes.ARMOR_TOUGHNESS)) : 0D;
    double wanted = CombatMath.armorReduced(damage, armor, toughness) / kept;
    double low = damage;
    double high = wanted * 5D;
    for (int i = 0; i < SEARCH_STEPS; i++) {
      double middle = (low + high) * 0.5D;
      if (CombatMath.armorReduced(middle, armor, toughness) < wanted) {
        low = middle;
      } else {
        high = middle;
      }
    }
    return high;
  }

  private static int epf(ItemRef piece, DamageCause cause) {
    int epf = piece.enchantmentLevel(EnchantBoost.PROTECTION);
    if (FIRE.contains(cause)) {
      epf += 2 * piece.enchantmentLevel(EnchantBoost.FIRE_PROTECTION);
    } else if (BLAST.contains(cause)) {
      epf += 2 * piece.enchantmentLevel(EnchantBoost.BLAST_PROTECTION);
    } else if (cause == DamageCause.PROJECTILE) {
      epf += 2 * piece.enchantmentLevel(EnchantBoost.PROJECTILE_PROTECTION);
    }
    return epf;
  }

  private static boolean active(Map<UUID, Long> until, @Nullable EntityRef entity) {
    if (entity == null || until.isEmpty()) {
      return false;
    }
    Long end = until.get(entity.uuid());
    return end != null && end > now();
  }

  private static long now() {
    return AdaptApi.platform().host().currentTick();
  }

  @ConfigDescription("A landed bash switches off the target's armor enchantments and cuts off a spell or a drink.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a creature's armor enchantments stay dark at levels 1, 2 and 3.", impact = "Higher values leave it open longer.")
    int[] suppressTicksByLevel = {80, 100, 120};
    @ConfigDoc(value = "Ticks a player's armor enchantments stay dark at levels 1, 2 and 3.", impact = "Higher values leave players open longer.")
    int[] playerSuppressTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Ticks an evoker, illusioner or witch cannot cast or drink after a bash.", impact = "Higher values keep casters quiet longer.")
    int castBlockTicks = 60;
    @ConfigDoc(value = "Ticks a bashed vex takes to come apart.", impact = "Higher values draw the unmaking longer.")
    int unmadeTicks = 16;
    @ConfigDoc(value = "Ticks the dark rune ring shows for resource pack viewers.", impact = "Higher values keep it longer.")
    int packTicks = 12;
  }
}
