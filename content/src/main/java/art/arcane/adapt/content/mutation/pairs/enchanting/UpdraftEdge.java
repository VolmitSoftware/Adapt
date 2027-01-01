package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Agility, second ability: melee hits landed in the air add a share of the weapon's damage
 * enchantments, and each airborne kill of a natural mob gives back a Skyrunner mid-air charge, and from level 2 a second
 * one for the dash: with Skyrunner learned its charges are the Air Dash charges, otherwise Air Dash's own come back.
 */
public final class UpdraftEdge extends PairAbility<UpdraftEdge.Config> {
  private final Map<UUID, Long> leftGroundAt = new ConcurrentHashMap<>();
  private final Map<UUID, Long> refundedAt = new ConcurrentHashMap<>();

  public UpdraftEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().airborneBonusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().chargesPerKillByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround()) {
      if (!leftGroundAt.isEmpty()) {
        leftGroundAt.remove(player.uuid());
      }
    } else {
      leftGroundAt.putIfAbsent(player.uuid(), AdaptApi.clock().tick());
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)
        || AbilityDamage.fixed(e) || (AbilityDamage.dealing() && !Windcut.striking(player))) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !airborne(player)) {
      return;
    }
    ItemRef weapon = player.inventory().mainHand();
    double bonus = byLevel(getConfig().airborneBonusByLevel, level) * (target instanceof PlayerRef ? getConfig().playerFactor : 1D)
        * EnchantBoost.damageBonus(weapon, target);
    if (!(bonus > 0D)) {
      return;
    }
    e.setDamage(e.damage() + bonus);
    hitFx(player, target, weapon);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || e.directDamager() != killer || victim instanceof PlayerRef || getActiveLevel(killer) <= 0
        || !airborne(killer) || Mutations.farmed(killer, victim)) {
      return;
    }
    Long last = refundedAt.get(killer.uuid());
    if (last != null && AdaptApi.clock().millis() - last < getConfig().refundSpacingMillis) {
      return;
    }
    fire(killer, victim, victim.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(EntityDeathEvent.class) == null) {
      return Outcome.MISSED;
    }
    int given = 0;
    for (int charge = 0; charge < byLevel(getConfig().chargesPerKillByLevel, use.level()) && AgilityDash.refundAirCharge(player); charge++) {
      given++;
    }
    if (given == 0) {
      return Outcome.MISSED;
    }
    refundedAt.put(player.uuid(), AdaptApi.clock().millis());
    refundFx(player);
    return Outcome.QUIET;
  }

  /** Feet off the ground for the configured ticks, on foot: not gliding, flying or riding. */
  boolean airborne(PlayerRef player) {
    Long since = leftGroundAt.get(player.uuid());
    return since != null && !player.isOnGround() && !player.isGliding() && !player.isFlying() && player.vehicle() == null
        && AdaptApi.clock().tick() - since >= getConfig().airborneTicks;
  }

  private void hitFx(PlayerRef player, LivingRef target, ItemRef weapon) {
    Loc contact = FxAnchors.contact(target, player.location());
    Rgb rune = EnchantingPairKit.runeColor(damageEnchantment(weapon));
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_UPDRAFT_EDGE, FxArgs.builder().color("rune", rune).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 5, 0D, 0.3D, 0D, 0.2D, 0.15D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.5F, 1.2F));
    EnchantingPairKit.packRise(this, contact, player, PackLook.GLYPH, rune, new Vec3(0.3D, 0.3D, 0.3D), 0.5D, 6);
  }

  private void refundFx(PlayerRef player) {
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    EnchantingCues.play(this, hand, EnchantingDeclarations.CUE_UPDRAFT_REFUND, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 4, 0D, 0D, 0D, 0.15D, 0.1D)
            .particle(Particles.CLOUD, 2, 0D, -0.9D, 0D, 0.2D, 0.02D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.5F));
    EnchantingPairKit.packMark(this, hand, player, PackLook.GUST_RING, SkillMaterial.AGILITY_AIR, new Vec3(0.5D, 0.5D, 0.5D),
        Quat.IDENTITY, 6);
  }

  /** The damage enchantment that colours the swirl: Sharpness, Smite or Bane, whichever the weapon carries. */
  private static Id damageEnchantment(ItemRef weapon) {
    for (Id id : new Id[]{EnchantBoost.SMITE, EnchantBoost.BANE_OF_ARTHROPODS, EnchantBoost.IMPALING}) {
      if (weapon.enchantmentLevel(id) > 0) {
        return id;
      }
    }
    return EnchantBoost.SHARPNESS;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    leftGroundAt.remove(e.player().uuid());
    refundedAt.remove(e.player().uuid());
  }

  @ConfigDescription("Airborne melee hits carry more of the weapon's enchantments, and airborne kills give back mid-air charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra share of the weapon's Sharpness, Smite, Bane or Impaling bonus an airborne hit adds at levels 1, 2 and 3.", impact = "Higher values hit harder in the air.")
    double[] airborneBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of the airborne bonus a player takes.", impact = "Higher values make air hits stronger in PvP.")
    double playerFactor = 0.5D;
    @ConfigDoc(value = "Fewest milliseconds between two refunds.", impact = "Higher values refund charges less often.")
    long refundSpacingMillis = 400L;
    @ConfigDoc(value = "Mid-air charges an airborne kill gives back at levels 1, 2 and 3; from level 2 the second one is the dash's.", impact = "Higher values keep you airborne longer.")
    int[] chargesPerKillByLevel = {1, 2, 2};
    @ConfigDoc(value = "Ticks your feet must be off the ground before a hit counts as airborne.", impact = "Higher values ask for longer airtime.")
    int airborneTicks = 6;
  }
}
