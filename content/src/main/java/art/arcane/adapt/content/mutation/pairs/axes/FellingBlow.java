package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Ranged, third ability: ranged marks, Axes fells. An arrow or trident that strikes a creature in the air
 * marks it for its shooter for a few seconds; an axe hit, swung or thrown, on a marked or levitating creature drives it
 * straight down and deals slam damage when it lands. Fliers are held down every tick until they touch ground or
 * fluid, and the slam is dealt where they are if the wait runs out.
 */
public final class FellingBlow extends PairAbility<FellingBlow.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  /** Ticks the shooter's mark shows. */
  static final int MARK_TICKS = 6;
  private static final Id ARROW_HIT_PLAYER = Id.minecraft("entity.arrow.hit_player");
  private static final Id CRIT = Id.minecraft("entity.player.attack.crit");
  private static final Id AXE_SCRAPE = Id.minecraft("item.axe.scrape");
  private static final ParticleSpec FEATHER_DUST = Particles.dust(SkillMaterial.RANGED_FLETCHING, 0.8F);
  private final Map<UUID, Map<UUID, Long>> marks = new ConcurrentHashMap<>();

  private final Map<UUID, Long> ready = new ConcurrentHashMap<>();
  private final Map<UUID, Object> draws = new ConcurrentHashMap<>();

  public FellingBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
    AxesKit.onImpact(Id.adapt("axes/pair/felling_blow"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().slamByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().markMillis, 0), 2);
    statLore(v, Format.duration(50L * byLevel(getConfig().guardTicks, level), 1), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  @ReceiveCancelledEvents
  public void draw(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (!event.startsItemUse() || !ItemKinds.isRanged(event.item()) || getActiveLevel(player) <= 0) {
      return;
    }
    Object token = new Object();
    draws.put(player.uuid(), token);
    watch(player, token, 1L);
  }

  private void watch(PlayerRef player, Object token, long delay) {
    UUID id = player.uuid();
    Runnable done = () -> draws.remove(id, token);
    if (!AdaptApi.scheduler().runEntity(player, () -> {
      if (draws.get(id) != token || !player.isOnline() || player.isDead() || !player.isHandRaised()
          || !ItemKinds.isRanged(player.activeItem()) || getActiveLevel(player) <= 0) {
        done.run();
        return;
      }
      guard(player);
      watch(player, token, 4L);
    }, delay, done)) {
      done.run();
    }
  }

  private void guard(PlayerRef player) {
    long now = AdaptApi.clock().tick();
    if (now < ready.getOrDefault(player.uuid(), 0L)) {
      return;
    }
    PlayerInventoryRef pack = player.inventory();
    int slot = -1;
    double damage = 0D;
    for (int i = 0; i < 9; i++) {
      ItemRef item = pack.item(i);
      if (!ItemKinds.isAxe(item) || item.maxDamage() > 0 && !item.isUnbreakable() && item.damage() >= item.maxDamage() - 1) {
        continue;
      }
      double hit = AxeThrow.meleeBaseDamage(item.type());
      if (hit > damage) {
        damage = hit;
        slot = i;
      }
    }
    if (slot < 0) {
      return;
    }
    LivingRef closest = null;
    double distance = 9.001D;
    for (LivingRef mob : AxesKit.around(player, player.location(), 3D)) {
      double next = mob.location().position().distanceSquared(player.location().position());
      if (next >= distance || !(mob.has(EntityTrait.MONSTER) || mob.has(EntityTrait.ENEMY))
          || TargetRules.claimed(mob) || TargetRules.isBoss(mob) || !player.hasLineOfSight(mob)
          || !TargetRules.harmable(this, player, mob) || Mutations.farmed(player, mob) || getActiveDamageLevel(player, mob) <= 0) {
        continue;
      }
      distance = next;
      closest = mob;
    }
    if (closest == null) {
      return;
    }
    ItemRef axe = pack.item(slot).copy();
    if (!AxesKit.strikeWith(player, axe, closest, damage)) {
      return;
    }
    pack.setItem(slot, axe);
    int level = getActiveLevel(player);
    ready.put(player.uuid(), now + byLevel(getConfig().guardTicks, level));
    Vec3 away = closest.location().position().subtract(player.location().position());
    Vec3 flat = new Vec3(away.x(), 0D, away.z());
    if (flat.lengthSquared() > 1.0E-6D) {
      closest.setVelocity(flat.normalize().multiply(byLevel(getConfig().guardPush, level)).add(new Vec3(0D, 0.32D, 0D)));
    }
    fx(closest.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.CRIT, 7, 0.25D).sound(AXE_SCRAPE, 0.65F, 1.2F);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null) {
      fell(hit.attacker(), hit.target());
    }
  }

  /** A thrown axe's impact fells; any other arrow, spectral arrow or trident of the player's marks. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
      return;
    }
    ProjectileRef projectile = e.projectile();
    if (!projectile.has(EntityTrait.ARROW) || AxesKit.isThrownAxe(projectile)
        || !(projectile.shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !(e.hitEntity() instanceof LivingRef target) || target.has(EntityTrait.BOSS) || !airborne(target)) {
      return;
    }
    marks.computeIfAbsent(player.uuid(), (UUID key) -> new ConcurrentHashMap<>())
        .put(target.uuid(), System.currentTimeMillis() + getConfig().markMillis);
    mark(player, target, projectile.location().position().subtract(target.location().position()));
  }

  /** The mark, for the shooter alone: feathers flicking out of where the arrow struck. */
  private void mark(PlayerRef player, LivingRef target, Vec3 hit) {
    FxAttach shown = Fx.attachOwn(this, player, new FxCue(AxesDeclarations.CUE_FELLING_MARK, FxArgs.builder()
        .entity("target", target.uuid()).vector("hit", hit).build()), FxKind.FUNCTIONAL);
    if (shown.active()) {
      if (!AdaptApi.scheduler().runEntity(player, shown::end, MARK_TICKS)) {
        shown.end();
      }
      return;
    }
    fx(target.location().add(hit), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).only(player)
        .particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.1D, 0.05D)
        .sound(ARROW_HIT_PLAYER, 0.3F, 1.4F);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
    ready.remove(e.player().uuid());
    draws.remove(e.player().uuid());
  }

  private void impact(AxesKit.Impact impact) {
    if (impact.hitEntity() instanceof LivingRef target) {
      fell(impact.thrower(), target);
    }
  }

  private void fell(PlayerRef player, LivingRef target) {
    if (getActiveLevel(player) <= 0 || (!marked(player, target) && !target.hasEffect(LEVITATION))
        || !canDamageTarget(player, target)) {
      return;
    }
    if (fire(player, target, target.location(), false)) {
      Map<UUID, Long> mine = marks.get(player.uuid());
      if (mine != null) {
        mine.remove(target.uuid());
      }
    }
  }

  /** Whether {@code player}'s arrow marked {@code target} and the mark still holds; drops expired marks. */
  private boolean marked(PlayerRef player, LivingRef target) {
    Map<UUID, Long> mine = marks.get(player.uuid());
    if (mine == null) {
      return false;
    }
    long now = System.currentTimeMillis();
    mine.values().removeIf((Long until) -> until < now);
    return mine.containsKey(target.uuid());
  }

  /** Levitating, or off the ground and out of fluid with two passable blocks under its feet. */
  private static boolean airborne(LivingRef target) {
    if (target.hasEffect(LEVITATION)) {
      return true;
    }
    if (target.isOnGround() || target.isInWater() || target.isInLava()) {
      return false;
    }
    BlockRef feet = target.world().blockAt(target.location());
    return feet.relative(0, -1, 0).isPassable() && feet.relative(0, -2, 0).isPassable();
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    if (target.hasEffect(LEVITATION)) {
      target.removeEffect(LEVITATION);
    }
    target.setVelocity(new Vec3(0D, -getConfig().slamSpeed, 0D));
    drive(use.player(), target);
    land(use.player(), target, byLevel(getConfig().slamByLevel, use.level()), getConfig().maxWaitTicks);
    return Outcome.INSTANT;
  }

  /** The fell: a vertical chop down through the creature in the plane of the attacker's look. */
  private void drive(PlayerRef player, LivingRef target) {
    double height = target.height();
    Fx.cue(this, target.location(), new FxCue(AxesDeclarations.CUE_FELLING_DRIVE, FxArgs.builder()
            .vector("direction", player.eyeLocation().direction()).number("height", height).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 6, 0D, height, 0D, 0.2D, 0.1D)
            .particle(FEATHER_DUST, 2, 0D, height * 0.75D, 0D, 0.15D, 0D)
            .chord(CRIT, 0.6F, 0.7F, AXE_SCRAPE, 0.4F, 0.8F));
  }

  private void land(PlayerRef player, LivingRef target, double damage, int ticksLeft) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    if (target.isInWater() || target.isInLava()) {
      AbilityDamage.deal(target, damage, player);
      return;
    }
    if (target.isOnGround()) {
      AbilityDamage.deal(target, damage, player);
      AxeFidelity.shock(target.location(), Math.max(1.5D, target.width() * 2D), 0.8D, player);
      return;
    }
    if (ticksLeft <= 0) {
      AbilityDamage.deal(target, damage, player);
      return;
    }
    target.setVelocity(new Vec3(0D, -getConfig().slamSpeed, 0D));
    AdaptApi.scheduler().runEntity(target, () -> land(player, target, damage, ticksLeft - 1), 1);
  }

  @Override
  public void unregister() {
    marks.clear();
    draws.clear();
    ready.clear();
    super.unregister();
  }

  @ConfigDescription("Arrows that strike a creature in the air mark it; an axe hit on a marked or levitating creature slams it into the ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage the slam deals on landing at levels 1, 2 and 3.", impact = "Higher values make the slam hurt more.")
    double[] slamByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Downward speed of the slam, in blocks per tick.", impact = "Higher values bring the mob down faster.")
    double slamSpeed = 1.5D;
    @ConfigDoc(value = "Most ticks to wait for the mob to land before the slam is dealt where it is.", impact = "Raise it for very high fliers.")
    int maxWaitTicks = 60;
    @ConfigDoc(value = "How long an arrow's mark on a creature in the air lasts, in milliseconds.", impact = "Higher values leave more time to close in with the axe.")
    long markMillis = 4_000L;

    @ConfigDoc(value = "Ticks between defensive axe strikes while drawing a bow.", impact = "Lower values protect a second draw sooner.")
    int[] guardTicks = {80, 60, 40};
    @ConfigDoc(value = "Speed of the defensive knockback in blocks per tick.", impact = "Higher values open more space for a shot.")
    double[] guardPush = {0.86D, 1.04D, 1.22D};

    public Config() {
      cooldownMillisByLevel = new long[]{5_000L, 4_000L, 3_000L};
    }
  }
}
