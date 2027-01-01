package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.ArmorStandStyle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Chronos, first ability: stored time winds a clockwork double in your crafted armor where you stand.
 * Hostile mobs near it turn on it, and every melee hit you land near it is struck again a moment later with the best
 * other weapon you crafted on your hotbar. The body is display parts over a hidden stand that takes the hits.
 */
public final class ClockworkDouble extends PairAbility<ClockworkDouble.Config> {
  private static final Id CLOCK = Id.minecraft("clock");
  private static final Id WARDEN = Id.minecraft("warden");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET};
  private final Map<UUID, Construct> byOwner = new ConcurrentHashMap<>();
  private final Map<UUID, Construct> byBody = new ConcurrentHashMap<>();

  public ClockworkDouble(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("armor_stand"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().echoShareByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().secondsCost), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Override
  public void unregister() {
    for (Construct construct : List.copyOf(byOwner.values())) {
      end(construct, false);
    }
    super.unregister();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    PlayerRef player = e.player();
    if (!player.isSneaking() || !CLOCK.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0
        || !readyToFire(player)) {
      return;
    }
    if (fire(player, null, player.location(), false, new WindUp())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    if (context(WindUp.class) == null || !ChronoTimeBottle.spendCarried(player, c.secondsCost)) {
      return Outcome.MISSED;
    }
    Construct previous = byOwner.get(player.uuid());
    if (previous != null) {
      end(previous, false);
    }
    int ticks = byLevel(c.durationTicksByLevel, use.level());
    Loc feet = player.location().withRotation(player.location().yaw(), 0F);
    EntityRef body = feet.world().spawnArmorStand(feet, ArmorStandStyle.bare().withCollidable(true).withLocked(true),
        (EntityRef stand) -> {
          Integrations.excludeFromStacking(stand);
          stand.setPersistent(false);
          if (stand instanceof LivingRef living) {
            living.setInvisible(true);
          }
          stand.setGravity(false);
          stand.setInvulnerable(false);
          stand.setSilent(true);
        });
    if (body == null) {
      return Outcome.MISSED;
    }
    ItemRef weapon = secondWeapon(player);
    Construct construct = new Construct(player, body, weapon, health(player), use.level(),
        ClockworkBody.open(this, player, feet, weapon, ticks + 2, c.viewRange));
    byOwner.put(player.uuid(), construct);
    byBody.put(body.uuid(), construct);
    taunt(player, body);
    long now = AdaptApi.clock().millis();
    HudStatus.duration(player.uuid(), this, now, ticks * 50L);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    sendCue(feet, player, FxArgs.builder().text("kind", "wind").build(), (FxEmitter fx) -> fx
        .dustRing(SkillMaterial.CHRONOS_BRASS, 0.6D, 12, 0.8F)
        .chord(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.6F, 1.2F, Sounds.BLOCK_LEVER_CLICK, 0.4F, 1.4F));
    tick(construct, 0);
    AdaptApi.scheduler().runEntity(body, () -> end(construct, true), ticks);
    return Outcome.QUIET;
  }

  /** Hits on the double come off its health and never reach the stand; the owner's own swings do nothing. */
  @Handle(priority = EventPriority.LOWEST)
  public void onBody(EntityDamageEvent e) {
    Construct struck = byBody.get(e.entity().uuid());
    if (struck == null) {
      return;
    }
    e.setCancelled(true);
    EntityRef attacker = e instanceof EntityDamageByEntityEvent hit
        ? (hit.causingEntity() == null ? hit.damager() : hit.causingEntity()) : null;
    if (attacker != null && !attacker.uuid().equals(struck.owner().uuid())) {
      struck.wound(e.damage());
      if (struck.health() <= 0D) {
        end(struck, true);
      }
    }
  }

  /** The owner's melee hit on a creature near the double is struck again by it a moment later. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Construct construct = byOwner.get(player.uuid());
    if (construct == null || construct.ended() || !target.location().sameWorld(construct.body().location())
        || target.location().distance(construct.body().location()) > getConfig().radius) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> echo(construct, target), getConfig().echoDelayTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Construct construct = byOwner.get(e.player().uuid());
    if (construct != null) {
      end(construct, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Construct construct = byOwner.get(e.player().uuid());
    if (construct != null) {
      end(construct, true);
    }
  }

  /** The double's strike: the weapon's damage and its vanilla enchantments, at the level's share. */
  void echo(Construct construct, LivingRef target) {
    PlayerRef player = construct.owner();
    if (construct.ended() || !player.isOnline() || !target.isValid() || target.isDead()
        || !TargetRules.harmable(this, player, target) || isProtectedFriendly(player, target)) {
      return;
    }
    ItemRef weapon = construct.weapon();
    double damage = echoDamage(weapon, target, construct.level());
    AbilityDamage.deal(target, damage, player);
    int fire = weapon == null ? 0 : weapon.enchantmentLevel(FIRE_ASPECT);
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * getConfig().fireTicksPerLevel));
    }
    Vec3 away = target.location().position().subtract(construct.body().location().position()).withY(0D);
    int knockback = weapon == null ? 0 : weapon.enchantmentLevel(KNOCKBACK);
    if (knockback > 0 && away.lengthSquared() > 1.0E-6D) {
      target.setVelocity(target.velocity().add(away.normalize().multiply(knockback * getConfig().knockbackPerLevel))
          .add(0D, getConfig().knockbackLift, 0D));
    }
    construct.swing();
    Loc contact = FxAnchors.contact(target, construct.body().location());
    sendCue(contact, player, FxArgs.builder().text("kind", "echo").vector("direction", away).build(),
        (FxEmitter fx) -> fx.particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.8F), 4, 0D, 0D, 0D, 0.15D, 0D)
            .particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.1D, 0.05D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.35F, 1.8F));
  }

  /** The echo's damage: the weapon's base and Sharpness, Smite or Bane at the share, or bare fists; halved against players. */
  double echoDamage(@Nullable ItemRef weapon, LivingRef target, int level) {
    double damage = weapon == null ? getConfig().fistDamage
        : (baseDamage(weapon.type()) + EnchantBoost.damageBonus(weapon, target)) * byLevel(getConfig().echoShareByLevel, level);
    return target instanceof PlayerRef ? damage * getConfig().playerShare : damage;
  }

  /** The highest-damage weapon the player crafted on their hotbar, the main hand's slot excluded; null for fists. */
  @Nullable ItemRef secondWeapon(PlayerRef player) {
    int held = player.inventory().heldSlot();
    ItemRef best = null;
    double bestDamage = 0D;
    for (int slot = 0; slot < getConfig().hotbarSlots; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (slot == held || item == null || item.isEmpty() || !isWeapon(item.type()) || !Forging.craftedBy(item, player)) {
        continue;
      }
      double damage = baseDamage(item.type());
      if (damage > bestDamage) {
        best = item.copyWithAmount(1);
        bestDamage = damage;
      }
    }
    return best;
  }

  /** The double's health: the base plus a point per share of the Masterwork points on the worn armor, capped. */
  double health(PlayerRef player) {
    int points = 0;
    for (EquipmentSlot slot : ARMOR) {
      points += Forging.points(player.inventory().armor(slot));
    }
    Config c = getConfig();
    return Math.min(c.maxHealth, c.baseHealth + (double) points / Math.max(1, c.healthPerPoints));
  }

  static boolean isWeapon(Id type) {
    String path = type.isMinecraft() ? type.path() : "";
    return path.endsWith("_sword") || path.endsWith("_axe") || path.equals("mace") || path.equals("trident");
  }

  static double baseDamage(Id type) {
    String path = type.isMinecraft() ? type.path() : "";
    if (path.endsWith("_axe")) {
      return AxeThrow.meleeBaseDamage(type);
    }
    return switch (path) {
      case "trident" -> 9D;
      case "netherite_sword" -> 8D;
      case "diamond_sword" -> 7D;
      case "iron_sword", "mace" -> 6D;
      case "stone_sword", "copper_sword" -> 5D;
      default -> 4D;
    };
  }

  /** Hostile mobs near the double turn on it for the taunt's length. */
  private void taunt(PlayerRef owner, EntityRef body) {
    if (!(body instanceof LivingRef standIn)) {
      return;
    }
    double radius = getConfig().tauntRadius;
    for (EntityRef entity : body.world().entitiesIn(Box.around(body.location().position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof MobRef && candidate.has(EntityTrait.ENEMY))) {
      MobRef mob = (MobRef) entity;
      if (TargetRules.isBoss(mob) || WARDEN.equals(mob.type()) || isProtectedFriendly(owner, mob)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(standIn));
      AdaptApi.scheduler().runEntity(mob, () -> {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(standIn.uuid())) {
          mob.setTarget(null);
        }
      }, getConfig().tauntTicks);
    }
  }

  /** The quiet tick-tock while the double stands, one beat every period. */
  private void tick(Construct construct, int beat) {
    if (construct.ended()) {
      return;
    }
    Loc chest = construct.body().location().add(0D, getConfig().chestHeight, 0D);
    sendCue(chest, construct.owner(), FxArgs.builder().text("kind", "tick").integer("turn", beat)
        .flag("tock", beat % 2 == 1).build(), (FxEmitter fx) -> fx
        .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.2F, beat % 2 == 1 ? 1.2F : 1.6F));
    AdaptApi.scheduler().runEntity(construct.body(), () -> tick(construct, beat + 1), getConfig().tickPeriod);
  }

  private void end(Construct construct, boolean feedback) {
    if (!construct.finish()) {
      return;
    }
    byOwner.remove(construct.owner().uuid(), construct);
    byBody.remove(construct.body().uuid(), construct);
    if (feedback && construct.body().isValid()) {
      sendCue(construct.body().location(), construct.owner(), FxArgs.builder().text("kind", "end").build(),
          (FxEmitter fx) -> fx.particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.8F), 6, 0D, 1D, 0D, 0.3D, 0D)
              .sound(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.35F, 0.6F));
    }
    construct.close();
    construct.body().remove();
  }

  private void sendCue(Loc at, PlayerRef player, FxArgs args, Consumer<FxEmitter> fallback) {
    cue(at, new FxCue(CraftingPairCues.CLOCKWORK_DOUBLE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, fallback);
  }

  private record WindUp() {
  }

  /** One standing double: its owner, hidden body, echo weapon, health and display parts. */
  private final class Construct {
    private final PlayerRef owner;
    private final EntityRef body;
    private final @Nullable ItemRef weapon;
    private final int level;
    private final @Nullable ClockworkBody parts;
    private volatile double health;
    private volatile boolean ended;

    Construct(PlayerRef owner, EntityRef body, @Nullable ItemRef weapon, double health, int level, @Nullable ClockworkBody parts) {
      this.owner = owner;
      this.body = body;
      this.weapon = weapon;
      this.health = health;
      this.level = level;
      this.parts = parts;
    }

    PlayerRef owner() {
      return owner;
    }

    EntityRef body() {
      return body;
    }

    @Nullable ItemRef weapon() {
      return weapon;
    }

    int level() {
      return level;
    }

    double health() {
      return health;
    }

    void wound(double damage) {
      health -= Math.max(0D, damage);
    }

    boolean ended() {
      return ended;
    }

    /** Marks it ended; false when it already was. */
    synchronized boolean finish() {
      if (ended) {
        return false;
      }
      ended = true;
      return true;
    }

    /** The weapon part cuts down and back. */
    void swing() {
      if (parts != null) {
        parts.swing();
      }
    }

    void close() {
      if (parts != null) {
        parts.close();
      }
    }
  }

  @ConfigDescription("Stored time winds a clockwork double in your crafted armor that draws mobs and repeats your blows with your other crafted weapon.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored seconds a wind-up takes from a carried Time in a Bottle.", impact = "Higher values make the double cost more time.")
    double secondsCost = 20D;
    @ConfigDoc(value = "Ticks the double stands at levels 1, 2 and 3.", impact = "Higher values keep it fighting longer.")
    int[] durationTicksByLevel = {160, 200, 240};
    @ConfigDoc(value = "Share of the hotbar weapon's damage each echo deals at levels 1, 2 and 3.", impact = "Higher values make echoes hit harder.")
    double[] echoShareByLevel = {0.45D, 0.6D, 0.75D};
    @ConfigDoc(value = "Blocks from the double within which your hits are echoed.", impact = "Higher values let you fight further from it.")
    double radius = 6D;
    @ConfigDoc(value = "Ticks between your hit and the double's echo.", impact = "Higher values delay the second blow.")
    int echoDelayTicks = 5;
    @ConfigDoc(value = "Share of the echo's damage a player takes.", impact = "Higher values make echoes hit players harder.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Damage an echo deals with no crafted weapon on the hotbar.", impact = "Higher values make bare echoes hurt more.")
    double fistDamage = 1D;
    @ConfigDoc(value = "Hotbar slots searched for the echo weapon.", impact = "Lower values search fewer slots.")
    int hotbarSlots = 9;
    @ConfigDoc(value = "Burn ticks per Fire Aspect level on an echo.", impact = "Higher values burn longer.")
    int fireTicksPerLevel = 80;
    @ConfigDoc(value = "Push per Knockback level on an echo, in blocks per tick.", impact = "Higher values push further.")
    double knockbackPerLevel = 0.5D;
    @ConfigDoc(value = "Lift added to an echo's knockback, in blocks per tick.", impact = "Higher values pop targets up more.")
    double knockbackLift = 0.1D;
    @ConfigDoc(value = "Blocks within which hostile mobs turn on the double when it appears.", impact = "Higher values pull more mobs.")
    double tauntRadius = 8D;
    @ConfigDoc(value = "Ticks the mobs stay on the double.", impact = "Higher values hold their attention longer.")
    int tauntTicks = 40;
    @ConfigDoc(value = "The double's health before the Masterwork bonus.", impact = "Higher values make it harder to break.")
    double baseHealth = 20D;
    @ConfigDoc(value = "Masterwork points on your worn armor per extra point of health.", impact = "Lower values give more health per point.")
    int healthPerPoints = 20;
    @ConfigDoc(value = "Most health the double can have.", impact = "Higher values let better armor build a tougher double.")
    double maxHealth = 40D;
    @ConfigDoc(value = "Ticks between clock beats while the double stands.", impact = "Lower values tick faster.")
    int tickPeriod = 10;
    @ConfigDoc(value = "Height of the clock beat above the feet, in blocks.", impact = "Moves the beat up or down.")
    double chestHeight = 1.2D;
    @ConfigDoc(value = "Blocks within which players see the double.", impact = "Higher values show it further away.")
    double viewRange = 48D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
