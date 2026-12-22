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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Enchanting leading Blocking, second ability: a raised enchanted shield also blocks magic from the front, and each
 * hostile spell it stops stores a rune charge that the next Mirror Guard timed block or Tempered Aegis bash releases as
 * a burst.
 */
public final class Spellguard extends PairAbility<Spellguard.Config> {
  private static final Id MAGIC = Id.minecraft("magic");

  private final Map<UUID, List<Long>> charges = playerState();
  private final Map<UUID, Long> warded = playerState();
  private final Map<UUID, Long> clouds = playerState();
  private Subscription timed = Subscription.NONE;
  private Subscription bashed = Subscription.NONE;

  public Spellguard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, tier(level), 1);
    statLore(v, getConfig().maxCharges, 2);
    statLore(v, Format.f(getConfig().chargeDamage, 0), 3);
    statLore(v, Format.pc(getConfig().perEnchantLevel, 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    timed = MirrorGuard.onCancel((PlayerRef guard, EntityDamageByEntityEvent hit) -> {
      EntityRef source = BlockingParry.attacker(hit.damager()) != null ? BlockingParry.attacker(hit.damager()) : hit.damager();
      release(guard, source.location());
    });
    bashed = TemperedAegis.onBash((PlayerRef striker, LivingRef target) -> release(striker, target.location()));
  }

  @Override
  public void unregister() {
    timed.cancel();
    bashed.cancel();
    timed = Subscription.NONE;
    bashed = Subscription.NONE;
    super.unregister();
  }

  private static int tier(int level) {
    return Math.min(3, Math.max(1, level));
  }

  /** The shield a magic block needs: raised, enchanted, and held by a player who has the ability. */
  private @Nullable ItemRef guarding(PlayerRef player) {
    if (!player.isBlocking() || getActiveLevel(player) <= 0) {
      return null;
    }
    ItemRef shield = ShieldFlank.shield(player);
    return ShieldFlank.enchanted(shield) ? shield : null;
  }

  /** Whether {@code token} is a magic source the ability stops at {@code level}. */
  boolean stops(String token, int level) {
    Config c = getConfig();
    return (level >= 1 && List.of(c.levelOneSources).contains(token)) || (level >= 2 && List.of(c.levelTwoSources).contains(token))
        || (level >= 3 && List.of(c.levelThreeSources).contains(token));
  }

  private boolean stopsHit(EntityDamageByEntityEvent e, int level) {
    return stops(e.damager().type().path(), level) || stops(e.cause().name().toLowerCase(), level);
  }

  private boolean harmful(Id effect) {
    return List.of(getConfig().harmfulEffects).contains(effect.path());
  }

  private boolean harmfulCloud(AreaEffectCloudApplyEvent e) {
    return e.customEffects().stream().anyMatch((EffectInstance effect) -> harmful(effect.type()))
        || (e.basePotion() != null && List.of(getConfig().harmfulPotions).contains(e.basePotion().path()));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender) || e.damage() <= 0D) {
      return;
    }
    ItemRef shield = guarding(defender);
    if (shield == null || !stopsHit(e, tier(getActiveLevel(defender)))
        || !ShieldFlank.covered(defender, e.damager(), getConfig().frontArcAlignment)) {
      return;
    }
    fire(defender, null, defender.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef defender = use.player();
    e.setCancelled(true);
    warded.put(defender.uuid(), AdaptApi.clock().millis() + getConfig().wardMillis);
    ShieldAbility.Guard.blockedFromArc(this, defender, e);
    store(defender, BlockingParry.attacker(e.damager()), e.damager());
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    if (e.effects().stream().noneMatch((EffectInstance effect) -> harmful(effect.type()))) {
      return;
    }
    EntityRef thrower = e.potion().shooter() != null ? e.potion().shooter() : e.potion();
    for (LivingRef reached : e.affected().keySet()) {
      if (reached instanceof PlayerRef defender && wardPotion(defender, thrower)) {
        store(defender, thrower instanceof LivingRef living ? living : null, e.potion());
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AreaEffectCloudApplyEvent e) {
    if (!harmfulCloud(e)) {
      return;
    }
    EntityRef thrower = e.source() != null ? e.source() : e.cloud();
    long now = AdaptApi.clock().millis();
    for (LivingRef reached : e.affected()) {
      if (reached instanceof PlayerRef defender && wardPotion(defender, thrower)) {
        Long last = clouds.get(defender.uuid());
        if (last == null || now - last >= getConfig().cloudChargeGapMillis) {
          clouds.put(defender.uuid(), now);
          store(defender, thrower instanceof LivingRef living ? living : null, e.cloud());
        }
      }
    }
  }

  private boolean wardPotion(PlayerRef defender, EntityRef thrower) {
    if (guarding(defender) == null || !ShieldFlank.covered(defender, thrower, getConfig().frontArcAlignment)) {
      return false;
    }
    warded.put(defender.uuid(), AdaptApi.clock().millis() + getConfig().wardMillis);
    return true;
  }

  /** Harmful effects a ward just stopped never land: potions and clouds from the front, Wither and Levitation from spells. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.action() == EntityPotionEffectEvent.Action.REMOVED
        || e.action() == EntityPotionEffectEvent.Action.CLEARED || e.cause() == EntityPotionEffectEvent.Cause.EXPIRATION) {
      return;
    }
    Long until = warded.get(player.uuid());
    if (until != null && AdaptApi.clock().millis() <= until && harmful(e.modifiedType())
        && getActiveLevel(player) > 0) {
      e.setCancelled(true);
    }
  }

  /** One charge for a hostile spell a ward stopped; yours, farmed or friendly magic stores nothing. */
  private void store(PlayerRef defender, @Nullable LivingRef attacker, EntityRef source) {
    boolean hostile = attacker == null || (!attacker.uuid().equals(defender.uuid()) && !Mutations.farmed(defender, attacker)
        && !TargetRules.isAlly(defender, attacker) && canDamageTarget(defender, attacker));
    if (!hostile) {
      return;
    }
    long now = AdaptApi.clock().millis();
    List<Long> held = charges.computeIfAbsent(defender.uuid(), (UUID id) -> new ArrayList<>());
    held.removeIf((Long expires) -> expires <= now);
    if (held.size() < getConfig().maxCharges) {
      held.add(now + getConfig().chargeLifeMillis);
    }
    Hand hand = BlockingShields.isShield(defender.inventory().offHand()) ? Hand.OFF_HAND : Hand.MAIN_HAND;
    Vec3 toward = source.location().position().subtract(defender.location().position()).withY(0D);
    FxArgs.Builder args = FxArgs.builder().integer("charges", held.size());
    if (toward.lengthSquared() > 1.0E-6D) {
      args.vector("dir", toward.normalize());
    }
    EnchantingCues.play(this, FxAnchors.shield(defender, hand), EnchantingDeclarations.CUE_SPELL_WARD, args.build(),
        FxPriority.COMBAT, defender, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 8, 0, 0, 0, 0.4D, 0.05D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 1.4F));
  }

  /** Charges the player holds right now, expired ones dropped. */
  int stored(PlayerRef player) {
    List<Long> held = charges.get(player.uuid());
    if (held == null) {
      return 0;
    }
    long now = AdaptApi.clock().millis();
    held.removeIf((Long expires) -> expires <= now);
    return held.size();
  }

  /** Spends every charge as one burst round {@code center}. */
  private void release(PlayerRef guard, Loc center) {
    int level = getActiveLevel(guard);
    ItemRef shield = ShieldFlank.shield(guard);
    int spent = level <= 0 ? 0 : stored(guard);
    if (spent <= 0 || shield == null) {
      return;
    }
    charges.remove(guard.uuid());
    Config c = getConfig();
    double damage = spent * c.chargeDamage * (1D + c.perEnchantLevel * ShieldFlank.enchantLevels(shield));
    for (EntityRef near : center.world().nearbyEntities(center.position(), c.burstRadius, c.burstRadius, c.burstRadius)) {
      if (near instanceof LivingRef target && !target.uuid().equals(guard.uuid())
          && near.location().position().distance(center.position()) <= c.burstRadius && canDamageTarget(guard, target)
          && !TargetRules.isAlly(guard, target)) {
        AbilityDamage.dealAs(target, target instanceof PlayerRef ? Math.min(c.playerCap, damage * c.playerFactor) : damage, MAGIC,
            guard);
      }
    }
    EnchantingCues.play(this, center, EnchantingDeclarations.CUE_SPELL_WARD,
        FxArgs.builder().flag("release", true).integer("charges", spent).number("radius", c.burstRadius).build(),
        FxPriority.COMBAT, guard, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 24, 0, 0.5D, 0, 1.2D, 0.2D)
            .sound(Id.minecraft("entity.evoker.cast_spell"), 0.7F, 0.6F));
  }

  @ConfigDescription("A raised enchanted shield blocks magic from the front and stores each blocked spell as a rune charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage sources stopped from level 1: an entity type or a damage cause.", impact = "More entries block more magic.")
    String[] levelOneSources = {"evoker_fangs", "guardian", "elder_guardian", "shulker_bullet"};
    @ConfigDoc(value = "Damage sources also stopped from level 2.", impact = "More entries block more magic.")
    String[] levelTwoSources = {"wither_skull", "dragon_fireball", "dragon_breath"};
    @ConfigDoc(value = "Damage sources also stopped at level 3.", impact = "More entries block more magic.")
    String[] levelThreeSources = {"sonic_boom"};
    @ConfigDoc(value = "Potion effects a ward keeps off you.", impact = "More entries ward more potions.")
    String[] harmfulEffects = {"instant_damage", "poison", "wither", "slowness", "weakness", "blindness", "nausea", "hunger",
        "mining_fatigue", "levitation", "darkness"};
    @ConfigDoc(value = "Base potions of a lingering cloud a ward treats as harmful.", impact = "More entries ward more clouds.")
    String[] harmfulPotions = {"harming", "strong_harming", "poison", "long_poison", "strong_poison", "slowness", "long_slowness",
        "strong_slowness", "weakness", "long_weakness", "turtle_master", "long_turtle_master", "strong_turtle_master"};
    @ConfigDoc(value = "Most rune charges the shield holds.", impact = "Higher values store bigger bursts.")
    int maxCharges = 3;
    @ConfigDoc(value = "Milliseconds a charge lasts.", impact = "Higher values keep charges longer.")
    long chargeLifeMillis = 30_000L;
    @ConfigDoc(value = "Magic damage each charge deals in the burst.", impact = "Higher values hit harder.")
    double chargeDamage = 4D;
    @ConfigDoc(value = "Extra share of burst damage per enchantment level on the shield.", impact = "Higher values reward enchanted shields.")
    double perEnchantLevel = 0.1D;
    @ConfigDoc(value = "Blocks the burst spreads from where the timed block or bash landed.", impact = "Higher values reach more creatures.")
    double burstRadius = 4D;
    @ConfigDoc(value = "Share of the burst a player takes.", impact = "Higher values make the burst hit players harder.")
    double playerFactor = 0.5D;
    @ConfigDoc(value = "Most burst damage a player takes.", impact = "Higher values make the burst hit players harder.")
    double playerCap = 6D;
    @ConfigDoc(value = "Lowest alignment between your facing and the caster for the shield to cover a spell; 0 is the half plane in front.", impact = "Higher values narrow the ward.")
    double frontArcAlignment = 0D;
    @ConfigDoc(value = "Milliseconds after a block in which harmful effects from that spell are refused.", impact = "Higher values catch effects that land late.")
    long wardMillis = 250L;
    @ConfigDoc(value = "Fewest milliseconds between two charges from one lingering cloud.", impact = "Higher values stop a cloud filling the shield at once.")
    long cloudChargeGapMillis = 1_000L;
  }
}
