package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Nether leading Blocking, first ability: every hit the raised shield blocks stores its damage as heat, up to a cap.
 * Swap-hands while blocking vents all of it as a cone of fire that splits the heat across what stands in front, never
 * less than half of it each, throws them back and sears them.
 */
public final class HeatSink extends PairAbility<HeatSink.Config> {
  private static final Id WITHER_SKULL = Id.minecraft("wither_skull");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");

  private final Map<UUID, Heat> heat = playerState();
  private final Map<UUID, Before> incoming = playerState();
  private final Subscription blocks;

  public HeatSink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    blocks = MirrorGuard.onBlocked(this::blocked);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
    statLore(v, Format.pc(getConfig().minShare, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** The hit's damage before any shield or guard touches it, kept for the block that may follow. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && !AbilityDamage.dealing() && getActiveLevel(defender) > 0) {
      incoming.put(defender.uuid(), new Before(e.dispatchId(), e.damage()));
    }
  }

  /** A hit the raised shield fully stopped: its damage becomes heat, doubled for fire, blasts and wither shots. */
  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(defender);
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (level <= 0 || attacker == null || AbilityDamage.dealing() || !natural(defender, attacker)) {
      return;
    }
    Before before = incoming.get(defender.uuid());
    double damage = before != null && before.dispatch() == hit.dispatchId() ? before.damage()
        : Math.max(hit.damage(), hit.blockedDamage());
    if (damage <= 0D) {
      return;
    }
    if (fiery(hit)) {
      damage *= getConfig().fieryMultiplier;
    }
    double cap = byLevel(getConfig().capByLevel, level);
    long now = AdaptApi.clock().tick();
    Heat held = heat.computeIfAbsent(defender.uuid(), (UUID id) -> new Heat());
    held.stored = Math.min(cap, held.now(now, decayDelayTicks(), getConfig().decayPerSecond) + damage);
    held.since = now;
    showHeat(defender, held.stored, cap);
    cue(defender, new FxCue(NetherDeclarations.Cues.HEAT_SINK, FxArgs.builder()
            .number("heat", held.stored / cap)
            .flag("main", BlockingShields.isShield(defender.inventory().mainHand()))
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
        .particle(Particles.dust(SkillMaterial.NETHER_EMBER, 0.7F), 2 + (int) Math.round(4D * held.stored / cap), 0D,
            1.15D, 0D, 0.25D, 0D)
        .particle(Particles.SMALL_FLAME, 1, 0D, 1.1D, 0D, 0.2D, 0.01D));
    long stamp = now;
    AdaptApi.scheduler().runEntity(defender, () -> fade(defender, stamp), decayDelayTicks() + 20L);
  }

  /** Keeps the HUD meter in step with the heat while it fades, once a second until it is gone or topped up again. */
  private void fade(PlayerRef player, long stamp) {
    Heat held = heat.get(player.uuid());
    int level = getActiveLevel(player);
    if (held == null || held.since != stamp || level <= 0 || !player.isOnline()) {
      return;
    }
    double now = held.now(AdaptApi.clock().tick(), decayDelayTicks(), getConfig().decayPerSecond);
    showHeat(player, now, byLevel(getConfig().capByLevel, level));
    if (now <= 0D) {
      heat.remove(player.uuid(), held);
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> fade(player, stamp), 20L);
  }

  /** Swap-hands with a raised shield vents the heat; the hands never swap while the shield is up. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!player.isBlocking() || !BlockingShields.held(this, player) || getActiveLevel(player) <= 0) {
      return;
    }
    e.setCancelled(true);
    if (stored(player) > 0D && readyToFire(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double vented = stored(player);
    if (vented <= 0D) {
      return Outcome.MISSED;
    }
    heat.remove(player.uuid());
    int level = use.level();
    double range = byLevel(getConfig().rangeByLevel, level);
    Vec3 look = player.eyeLocation().direction().withY(0D);
    Vec3 facing = look.lengthSquared() > 1.0E-6D ? look.normalize() : new Vec3(0D, 0D, 1D);
    List<LivingRef> struck = cone(player, facing, range);
    double each = share(vented, struck.size());
    for (LivingRef target : struck) {
      boolean isPlayer = target instanceof PlayerRef;
      AbilityDamage.deal(target, isPlayer ? each * getConfig().playerShare : each, player);
      Vec3 push = facing.multiply(getConfig().knockback);
      target.setVelocity(target.velocity().add(push.x(), getConfig().lift, push.z()));
      NetherBurn.sear(this, target, isPlayer ? getConfig().searDps * getConfig().playerShare : getConfig().searDps,
          getConfig().searTicks, player);
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    showHeat(player, 0D, byLevel(getConfig().capByLevel, level));
    Loc at = player.location();
    double arc = getConfig().coneDegrees;
    cue(player, new FxCue(NetherDeclarations.Cues.HEAT_SINK, FxArgs.builder()
            .flag("vent", true)
            .vector("direction", facing)
            .number("range", range)
            .number("arc", arc)
            .number("heat", vented / byLevel(getConfig().capByLevel, level))
            .integer("hits", struck.size())
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          for (double turn = -arc * 0.5D; turn <= arc * 0.5D + 1.0E-6D; turn += arc / 4D) {
            Vec3 ray = turn(facing, turn);
            fallback.trail(Particles.FLAME, ray.x(), 0D, ray.z(), range, 7);
          }
          fallback.trail(Particles.SOUL_FIRE_FLAME, facing.x(), 0D, facing.z(), range, 5)
              .burst(Particles.SMOKE, 6, 0.4D)
              .chord(Sounds.ENTITY_BLAZE_SHOOT, 0.9F, 0.9F, Sounds.ITEM_FIRECHARGE_USE, 0.7F, 0.8F);
          ElementLooks.flamesRig(this, at.add(facing.multiply(range * 0.6D)), Math.max(0.6D, range * 0.25D), 0.9D, false, 12,
              FxKind.AESTHETIC, player);
        });
    return Outcome.QUIET;
  }

  /** Each target's share of the vented heat: an even split, never below the configured share of the whole. */
  double share(double vented, int targets) {
    return targets <= 0 ? 0D : Math.max(vented / targets, vented * getConfig().minShare);
  }

  /** The player's heat now, after the fade. */
  double stored(PlayerRef player) {
    Heat held = heat.get(player.uuid());
    return held == null ? 0D : held.now(AdaptApi.clock().tick(), decayDelayTicks(), getConfig().decayPerSecond);
  }

  private long decayDelayTicks() {
    return Math.max(0L, getConfig().decayDelayMillis / 50L);
  }

  private void showHeat(PlayerRef player, double stored, double cap) {
    HudStatus.charges(player.uuid(), this, (int) Math.ceil(stored), (int) Math.ceil(cap));
  }

  /** A natural mob or another player: never the defender's own pet or golem, an ally, or a farmed mob. */
  private static boolean natural(PlayerRef defender, LivingRef attacker) {
    if (attacker.uuid().equals(defender.uuid()) || TargetRules.isAlly(defender, attacker)) {
      return false;
    }
    if (attacker instanceof PlayerRef) {
      return true;
    }
    return attacker.tameOwner() == null && NetherKit.golemOwner(attacker) == null && !Mutations.farmed(defender, attacker);
  }

  /** Fire, a blast or a wither shot: a fireball, a wither skull, a burning attacker or arrow, or a Fire Aspect blade. */
  static boolean fiery(EntityDamageByEntityEvent hit) {
    if (hit.cause() == DamageCause.ENTITY_EXPLOSION || hit.cause() == DamageCause.BLOCK_EXPLOSION) {
      return true;
    }
    EntityRef damager = hit.damager();
    if (damager.has(EntityTrait.FIREBALL) || WITHER_SKULL.equals(damager.type()) || damager.fireTicks() > 0) {
      return true;
    }
    ItemRef weapon = damager instanceof LivingRef living ? living.equipment(EquipmentSlot.MAIN_HAND) : null;
    return weapon != null && weapon.enchantmentLevel(FIRE_ASPECT) > 0;
  }

  /** The creatures in the vent cone the player may hurt, nearest first, at most the configured count. */
  private List<LivingRef> cone(PlayerRef player, Vec3 facing, double range) {
    double cos = Math.cos(Math.toRadians(getConfig().coneDegrees * 0.5D));
    Vec3 origin = player.location().position();
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : player.world().entitiesIn(Box.around(origin, range, range, range),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) entity;
      Vec3 to = living.location().position().subtract(origin);
      Vec3 flat = new Vec3(to.x(), 0D, to.z());
      if (living.uuid().equals(player.uuid()) || living.has(EntityTrait.ARMOR_STAND) || to.lengthSquared() > range * range
          || flat.lengthSquared() < 1.0E-6D || flat.normalize().dot(facing) < cos
          || isProtectedFriendly(player, living) || !TargetRules.harmable(this, player, living)) {
        continue;
      }
      found.add(living);
    }
    found.sort(Comparator.comparingDouble((LivingRef living) -> living.location().position().distanceSquared(origin)));
    return found.size() > getConfig().maxTargets ? new ArrayList<>(found.subList(0, getConfig().maxTargets)) : found;
  }

  private static Vec3 turn(Vec3 facing, double degrees) {
    double radians = Math.toRadians(degrees);
    double cos = Math.cos(radians);
    double sin = Math.sin(radians);
    return new Vec3(facing.x() * cos - facing.z() * sin, 0D, facing.x() * sin + facing.z() * cos);
  }

  /** Stored heat and the tick it was last topped up; it holds for the decay delay, then falls each second. */
  private static final class Heat {
    double stored;
    long since;

    double now(long tick, long delayTicks, double perSecond) {
      long idle = tick - since - delayTicks;
      return idle <= 0L ? stored : Math.max(0D, stored - (perSecond * idle / 20D));
    }
  }

  private record Before(long dispatch, double damage) {
  }

  @ConfigDescription("Hits your raised shield blocks fill it with heat; swap-hands while blocking vents it as a cone of fire.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most heat the shield holds at levels 1, 2 and 3; a blocked hit stores its damage.", impact = "Higher values allow a bigger vent.")
    double[] capByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "How long the heat holds after the last blocked hit before it starts to fade, in milliseconds.", impact = "Higher values keep heat through longer pauses.")
    long decayDelayMillis = 5000L;
    @ConfigDoc(value = "Heat lost each second once it fades.", impact = "Higher values empty an idle shield faster.")
    double decayPerSecond = 1D;
    @ConfigDoc(value = "Heat multiplier for blocked fire, blasts and wither shots.", impact = "Higher values reward blocking fire.")
    double fieryMultiplier = 2D;
    @ConfigDoc(value = "Length of the vent cone at levels 1, 2 and 3, in blocks.", impact = "Higher values reach further.")
    double[] rangeByLevel = {5D, 6D, 7D};
    @ConfigDoc(value = "Full width of the vent cone, in degrees.", impact = "Higher values catch more to the sides.")
    double coneDegrees = 70D;
    @ConfigDoc(value = "Most creatures one vent hits.", impact = "Higher values hit bigger crowds and cost more server time.")
    int maxTargets = 6;
    @ConfigDoc(value = "Least share of the whole vented heat each target takes.", impact = "Higher values hurt crowds more.")
    double minShare = 0.5D;
    @ConfigDoc(value = "Share of the vent damage and sear a player takes.", impact = "Higher values make the vent stronger in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Horizontal push the vent gives each creature it hits.", impact = "Higher values throw creatures further.")
    double knockback = 0.9D;
    @ConfigDoc(value = "Upward push the vent gives each creature it hits.", impact = "Higher values lift creatures off their feet.")
    double lift = 0.35D;
    @ConfigDoc(value = "Sear damage per second on creatures the vent hits.", impact = "Higher values burn harder.")
    double searDps = 1D;
    @ConfigDoc(value = "How long the vent sears what it hits, in ticks.", impact = "Higher values burn longer.")
    int searTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{4000L, 4000L, 4000L};
    }
  }
}
