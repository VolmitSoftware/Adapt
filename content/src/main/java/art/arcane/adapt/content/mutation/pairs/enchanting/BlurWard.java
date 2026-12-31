package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Agility, third ability: while you sprint, slide or fly on Skyrunner's charges, every Protection
 * level on your armor gives a chance to dodge a melee hit outright, sidestepping and bursting off like Untouchable.
 */
public final class BlurWard extends PairAbility<BlurWard.Config> {
  private static final List<Id> PROTECTIONS = List.of(EnchantBoost.PROTECTION, EnchantBoost.FIRE_PROTECTION,
      EnchantBoost.BLAST_PROTECTION, EnchantBoost.PROJECTILE_PROTECTION);
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  private final Map<UUID, Long> playerDodgedAt = new ConcurrentHashMap<>();
  private final Map<UUID, Long> refundedAt = new ConcurrentHashMap<>();

  public BlurWard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chancePerLevelByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().playerCapByLevel, level), 0), 3);
    statLore(v, onOff(level >= getConfig().refundAtLevel), 4);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef attacker)
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !moving(player)) {
      return;
    }
    boolean pvp = attacker instanceof PlayerRef;
    if (pvp) {
      Long dodged = playerDodgedAt.get(player.uuid());
      if (dodged != null && AdaptApi.clock().millis() - dodged < getConfig().playerRepeatMillis) {
        return;
      }
    }
    if (ThreadLocalRandom.current().nextDouble() < chance(protectionLevels(player), level, pvp)) {
      fire(player, attacker, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(e.damager() instanceof LivingRef attacker)) {
      return Outcome.MISSED;
    }
    Loc stood = player.location();
    e.setCancelled(true);
    long now = AdaptApi.clock().millis();
    boolean pvp = attacker instanceof PlayerRef;
    if (pvp) {
      playerDodgedAt.put(player.uuid(), now);
    }
    AgilityDodge.sidestep(this, player, attacker);
    Untouchable untouchable = PairAbility.owned(Untouchable.ID, Untouchable.class);
    if (untouchable != null && untouchable.isEnabled()) {
      untouchable.burst(player);
    }
    if (use.level() >= getConfig().refundAtLevel && !pvp && !Mutations.farmed(player, attacker)) {
      refund(player, now);
    }
    Vec3 away = player.location().position().subtract(stood.position()).withY(0D);
    dodgeFx(player, stood, away);
    return Outcome.QUIET;
  }

  private void refund(PlayerRef player, long now) {
    Long last = refundedAt.get(player.uuid());
    Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if ((last != null && now - last < getConfig().refundGateMillis) || skyrunner == null || !skyrunner.isEnabled()
        || !skyrunner.refundCharge(player)) {
      return;
    }
    refundedAt.put(player.uuid(), now);
    HudStatus.cooldown(player, this, getConfig().refundGateMillis);
  }

  /** The dodge chance against one hit: per Protection level, capped, both lowered against a player. */
  double chance(int protectionLevels, int level, boolean pvp) {
    double chance = protectionLevels * byLevel(getConfig().chancePerLevelByLevel, level);
    return pvp
        ? Math.min(chance * getConfig().playerFactor, byLevel(getConfig().playerCapByLevel, level))
        : Math.min(chance, byLevel(getConfig().capByLevel, level));
  }

  /** Protection, Fire, Blast and Projectile Protection levels summed over the four worn armor pieces. */
  static int protectionLevels(PlayerRef player) {
    int levels = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = player.equipment(slot);
      if (piece == null || piece.isEmpty()) {
        continue;
      }
      for (Id protection : PROTECTIONS) {
        levels += Math.max(0, piece.enchantmentLevel(protection));
      }
    }
    return levels;
  }

  /** Sprinting, in a Slipstream slide, or airborne on Skyrunner's charges; sneaking outside a slide is not moving. */
  private static boolean moving(PlayerRef player) {
    if (sliding(player)) {
      return true;
    }
    if (player.isSneaking()) {
      return false;
    }
    if (player.isSprinting()) {
      return true;
    }
    Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    return skyrunner != null && !player.isOnGround() && skyrunner.charges.containsKey(player.uuid());
  }

  /** Slipstream's slide: once Agility is mutated, Slipstream holds Slipstream Slide. */
  private static boolean sliding(PlayerRef player) {
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    return stream != null && stream.isEnabled() && stream.getActiveLevel(player) > 0 && stream.sliding(player);
  }

  private void dodgeFx(PlayerRef player, Loc stood, Vec3 away) {
    EnchantingCues.play(this, stood, EnchantingDeclarations.CUE_BLUR_WARD, FxArgs.builder().vector("side", away).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 8, 0D, 1D, 0D, 0.3D, 0.05D)
            .particle(Particles.CLOUD, 2, 0D, 0.2D, 0D, 0.15D, 0.02D)
            .sound(Sounds.ENTITY_PHANTOM_FLAP, 0.3F, 1.6F));
    EnchantingPairKit.packMark(this, stood.add(0D, 1D, 0D), player, PackLook.VEIL_SMALL, SkillMaterial.AGILITY_AIR,
        new Vec3(0.6D, 1.8D, 0.6D), Quat.IDENTITY, 8);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    playerDodgedAt.remove(e.player().uuid());
    refundedAt.remove(e.player().uuid());
  }

  @ConfigDescription("While you sprint, slide or fly, your armor's Protection gives a chance to dodge melee hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dodge chance per Protection level on your armor at levels 1, 2 and 3; Fire, Blast and Projectile Protection count too.", impact = "Higher values dodge more often.")
    double[] chancePerLevelByLevel = {0.02D, 0.025D, 0.03D};
    @ConfigDoc(value = "Highest dodge chance against mobs at levels 1, 2 and 3.", impact = "Higher values let heavy armor dodge more.")
    double[] capByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Share of the dodge chance that holds against players.", impact = "Higher values dodge players more often.")
    double playerFactor = 0.5D;
    @ConfigDoc(value = "Highest dodge chance against players at levels 1, 2 and 3.", impact = "Higher values dodge players more often.")
    double[] playerCapByLevel = {0.15D, 0.2D, 0.25D};
    @ConfigDoc(value = "Milliseconds after dodging a player in which that player's next hits always land.", impact = "Higher values make dodges against players rarer.")
    long playerRepeatMillis = 1_000L;
    @ConfigDoc(value = "Lowest level at which a dodge of a natural mob gives back a Skyrunner mid-air charge.", impact = "Lower values bring the refund earlier.")
    int refundAtLevel = 3;
    @ConfigDoc(value = "Fewest milliseconds between two charge refunds.", impact = "Higher values refund charges less often.")
    long refundGateMillis = 3_000L;
  }
}
