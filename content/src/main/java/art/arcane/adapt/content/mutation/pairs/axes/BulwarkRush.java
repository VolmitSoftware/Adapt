package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeMotion;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardKernels;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Axes leading Blocking, second ability: brace behind a raised shield while sneaking still, lower it and swing the axe
 * to rush forward. Frontal hits are cancelled during the rush, creatures in the path are shoved aside and hurt, and
 * the rush ends in a full axe swing with a bonus.
 */
public final class BulwarkRush extends PairAbility<BulwarkRush.Config> {
  private static final LegacyModifierKey END_SWING = LegacyModifierKey.of(Id.of("adapt", "axes-bulwark-rush-end"));
  private final Map<UUID, Long> bracedSince = playerState();
  private final Map<UUID, Long> armedUntil = playerState();
  private final Map<UUID, Rush> rushes = playerState();

  public BulwarkRush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().pathDamageByLevel, level), 1), 2);
  }

  /** Raising the shield while already sneaking starts the brace. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if ((e.action() == InteractAction.RIGHT_CLICK_AIR || e.action() == InteractAction.RIGHT_CLICK_BLOCK)
        && BlockingShields.isShield(e.item()) && player.isSneaking() && getActiveLevel(player) > 0) {
      bracedSince.put(player.uuid(), AdaptApi.clock().tick());
    }
  }

  /** Sneaking behind a raised shield starts the brace; standing up ends it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      bracedSince.remove(player.uuid());
    } else if (player.isHandRaised() && BlockingShields.isShield(player.activeItem()) && getActiveLevel(player) > 0) {
      bracedSince.put(player.uuid(), AdaptApi.clock().tick());
    }
  }

  /** Moving while braced starts the brace over. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    UUID id = e.player().uuid();
    if (!bracedSince.containsKey(id)) {
      return;
    }
    Vec3 step = e.to().position().subtract(e.from().position()).withY(0D);
    if (step.lengthSquared() > getConfig().stillTolerance * getConfig().stillTolerance) {
      bracedSince.put(id, AdaptApi.clock().tick());
    }
  }

  /** Lowering a shield held through a full brace arms the swing window. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    PlayerRef player = e.player();
    if (!BlockingShields.isShield(e.item())) {
      return;
    }
    Long since = bracedSince.remove(player.uuid());
    long now = AdaptApi.clock().tick();
    if (since != null && player.isSneaking() && now - since >= getConfig().braceTicks
        && e.ticksHeldFor() >= getConfig().braceTicks) {
      armedUntil.put(player.uuid(), now + getConfig().swingWindowTicks);
    }
  }

  /** The axe swing inside the armed window starts the rush. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef player = e.player();
    if (e.animation() != PlayerAnimationEvent.Animation.ARM_SWING) {
      return;
    }
    Long until = armedUntil.remove(player.uuid());
    if (until != null && AdaptApi.clock().tick() <= until && AxesKit.countsAsAxe(player, player.inventory().mainHand())
        && BlockingShields.isShield(player.inventory().offHand())) {
      fire(player, null, player.location(), false);
    }
  }

  /** During the rush a melee hit or shot from within the frontal cone is stopped; the shield takes no wear for it. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || rushes.isEmpty()) {
      return;
    }
    Rush rush = rushes.get(player.uuid());
    if (rush == null || AdaptApi.clock().tick() > rush.endTick() || !frontal(e)) {
      return;
    }
    if (e.cause() == DamageCause.ENTITY_ATTACK || e.cause() == DamageCause.ENTITY_SWEEP_ATTACK
        || e.cause() == DamageCause.PROJECTILE) {
      e.setCancelled(true);
      spark(player, e.damager().location());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef shield = player.inventory().offHand();
    if (!BlockingShields.isShield(shield) || player.hasCooldown(BlockingShields.SHIELD) || player.hasCooldown(shield.type())) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Vec3 heading = GuardKernels.flat(player.location().direction());
    int ticks = Math.max(1, getConfig().rushTicks);
    double distance = byLevel(getConfig().distanceByLevel, level);
    long now = AdaptApi.clock().tick();
    Rush rush = new Rush(heading, now + ticks, level, AxeMotion.grant(player, AxesDeclarations.KERNEL_BULWARK_RUSH,
        new MotionTuning(level, Map.of("speed", 2D * distance / (ticks + 1D), "ticks", (double) ticks, "cooldown", 0D))),
        new HashSet<>());
    rushes.put(player.uuid(), rush);
    if (rush.kernel()) {
      MotionLedger.port().charge(player, AxesDeclarations.KERNEL_BULWARK_RUSH, 1, 0);
    }
    BlockingShields.wear(this, player, getConfig().shieldCost);
    start(player, heading, ticks);
    step(player, rush, distance / ticks, 0, ticks);
    return Outcome.QUIET;
  }

  /** One tick of the rush: push on the vanilla path, then hurt and shove what stands in the way. */
  private void step(PlayerRef player, Rush rush, double speed, int tick, int ticks) {
    if (!player.isOnline() || player.isDead() || rushes.get(player.uuid()) != rush) {
      return;
    }
    Loc at = player.location();
    if (tick >= ticks || blocked(at, rush.heading())) {
      finish(player, rush);
      return;
    }
    if (!rush.kernel()) {
      player.setVelocity(rush.heading().multiply(speed).withY(Math.min(0D, player.velocity().y())));
    }
    double pathDamage = byLevel(getConfig().pathDamageByLevel, rush.level());
    for (LivingRef target : AxesKit.around(player, at, getConfig().pathRadius)) {
      Vec3 offset = target.location().position().subtract(at.position()).withY(0D);
      if (offset.dot(rush.heading()) < 0D || !rush.struck().add(target.uuid())) {
        continue;
      }
      if (TargetRules.harmable(this, player, target)) {
        AbilityDamage.deal(target, pathDamage, player);
      }
      if (TargetRules.movable(player, target)) {
        Vec3 side = new Vec3(-rush.heading().z(), 0D, rush.heading().x());
        double away = offset.dot(side) >= 0D ? 1D : -1D;
        target.setVelocity(side.multiply(away * getConfig().shoveSpeed).withY(getConfig().shoveLift));
      }
    }
    if (!AdaptApi.scheduler().runEntity(player, () -> step(player, rush, speed, tick + 1, ticks), 1L)) {
      rushes.remove(player.uuid(), rush);
    }
  }

  /** The end of the rush: one full-charge axe swing with the bonus at the creature ahead, then the chip cone. */
  private void finish(PlayerRef player, Rush rush) {
    rushes.remove(player.uuid(), rush);
    if (rush.kernel()) {
      AxeMotion.revoke(player, AxesDeclarations.KERNEL_BULWARK_RUSH);
    } else {
      player.setVelocity(player.velocity().multiply(0D).withY(player.velocity().y()));
    }
    LivingRef target = ahead(player, rush.heading());
    boolean hit = target != null && AxesKit.countsAsAxe(player, player.inventory().mainHand())
        && TargetRules.harmable(this, player, target) && swing(player, target, getConfig().endBonus);
    end(player, rush.heading(), hit);
  }

  /** The nearest creature in front within reach, or null. */
  private LivingRef ahead(PlayerRef player, Vec3 heading) {
    Loc at = player.location();
    double cone = Math.cos(Math.toRadians(getConfig().frontalDegrees));
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (LivingRef living : AxesKit.around(player, at, getConfig().endReach)) {
      Vec3 offset = living.location().position().subtract(at.position()).withY(0D);
      double length = offset.length();
      if (length > 1.0E-6D && offset.multiply(1D / length).dot(heading) >= cone && length < bestDistance) {
        best = living;
        bestDistance = length;
      }
    }
    return best;
  }

  /** As Headlong's arrival: a full-charge vanilla attack with the bonus, else the axe's melee damage as a strike. */
  private static boolean swing(PlayerRef player, LivingRef target, double bonus) {
    // The click that started this emptied the swing, and Bukkit cannot refill it.
    if (player.setAttackStrength(1F)) {
      boolean raised = END_SWING.setTransient(player, Attributes.ATTACK_DAMAGE, bonus, AttributeOperation.ADD_MULTIPLIED_TOTAL);
      try {
        if (player.attack(target)) {
          return true;
        }
      } finally {
        if (raised) {
          END_SWING.remove(player, Attributes.ATTACK_DAMAGE);
        }
      }
    }
    ItemRef axe = player.inventory().mainHand().copy();
    if (!AxesKit.strikeWith(player, axe, target, AxeThrow.meleeBaseDamage(axe.type()) * (1D + bonus))) {
      return false;
    }
    player.inventory().setMainHand(axe);
    return true;
  }

  /** Whether the hit's source stands within the frontal cone of the player's level facing. */
  private boolean frontal(EntityDamageByEntityEvent e) {
    Loc at = e.entity().location();
    Vec3 facing = GuardKernels.flat(at.direction());
    Vec3 toSource = e.damager().location().position().subtract(at.position()).withY(0D);
    if (toSource.lengthSquared() < 1.0E-6D) {
      return true;
    }
    return facing.dot(toSource.normalize()) >= Math.cos(Math.toRadians(getConfig().frontalDegrees));
  }

  /** A wall at the feet or the head one step ahead stops the rush. */
  private static boolean blocked(Loc at, Vec3 heading) {
    Loc next = at.add(heading.multiply(0.8D));
    BlockRef feet = at.world().blockAt(next.blockX(), next.blockY(), next.blockZ());
    BlockRef head = at.world().blockAt(next.blockX(), next.blockY() + 1, next.blockZ());
    return feet.isSolid() || head.isSolid();
  }

  private void start(PlayerRef player, Vec3 heading, int ticks) {
    Loc feet = player.location();
    Id ground = feet.world().blockAt(feet.blockX(), feet.blockY() - 1, feet.blockZ()).type();
    FxArgs args = FxArgs.builder().vector("direction", heading).integer("ticks", ticks).id("ground", ground).build();
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_BULWARK_RUSH, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(ground)), 8,
                -heading.x() * 0.6D, 0.1D, -heading.z() * 0.6D, 0.3D, 0.05D)
            .sound(Sounds.ENTITY_RAVAGER_STEP, 0.9F, 0.8F));
  }

  private void spark(PlayerRef player, Loc source) {
    Loc shield = FxAnchors.shield(player, Hand.OFF_HAND);
    FxArgs args = FxArgs.builder().flag("spark", true).vector("contact", shield.position())
        .vector("from", source.position()).build();
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_BULWARK_RUSH, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 6, shield.x() - player.location().x(), shield.y() - player.location().y(),
                shield.z() - player.location().z(), 0.15D, 0.2D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.1F));
  }

  private void end(PlayerRef player, Vec3 heading, boolean hit) {
    FxArgs args = FxArgs.builder().flag("end", true).flag("hit", hit).vector("direction", heading).build();
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_BULWARK_RUSH, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .trail(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("oak_planks"))),
                heading.x(), 0.2D, heading.z(), 2.0D, 10)
            .sound(Sounds.BLOCK_WOOD_BREAK, 1.0F, 0.5F));
  }

  /** One rush: its heading, last tick, level, whether a client kernel moves it and who it already struck. */
  private record Rush(Vec3 heading, long endTick, int level, boolean kernel, Set<UUID> struck) {
  }

  @ConfigDescription("Brace behind your shield while sneaking, then lower it and swing your axe to rush forward behind a frontal guard into a full cleave.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rush distance in blocks at levels 1, 2 and 3.", impact = "Higher values carry you further.")
    double[] distanceByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Damage each creature in the path takes at levels 1, 2 and 3.", impact = "Higher values hurt the line you break.")
    double[] pathDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Bonus on the closing axe swing, as a share of its damage.", impact = "Higher values make the finish hit harder.")
    double endBonus = 0.5D;
    @ConfigDoc(value = "Ticks the shield must be raised while sneaking still before lowering it arms the rush.", impact = "Higher values need a longer brace.")
    int braceTicks = 10;
    @ConfigDoc(value = "Ticks after lowering the shield in which an axe swing starts the rush.", impact = "Higher values give more time to swing.")
    int swingWindowTicks = 10;
    @ConfigDoc(value = "How long the rush runs, in ticks.", impact = "Lower values make it faster over the same distance.")
    int rushTicks = 8;
    @ConfigDoc(value = "Degrees either side of your facing within which hits are cancelled during the rush.", impact = "Higher values cover more of your flanks.")
    double frontalDegrees = 60D;
    @ConfigDoc(value = "Shield durability the rush costs.", impact = "Higher values wear the shield faster.")
    int shieldCost = 10;
    @ConfigDoc(value = "How far from you a creature counts as in the path, in blocks.", impact = "Higher values sweep a wider path.")
    double pathRadius = 1.3D;
    @ConfigDoc(value = "How far ahead the closing swing reaches, in blocks.", impact = "Higher values find a target further off.")
    double endReach = 3.5D;
    @ConfigDoc(value = "Sideways speed creatures in the path are shoved at.", impact = "Higher values throw them further aside.")
    double shoveSpeed = 0.7D;
    @ConfigDoc(value = "Upward speed of the shove.", impact = "Higher values lift them more.")
    double shoveLift = 0.25D;
    @ConfigDoc(value = "Most horizontal movement per move that still counts as standing still while bracing, in blocks.", impact = "Higher values forgive more shuffling.")
    double stillTolerance = 0.05D;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 7000L, 6000L};
    }
  }
}
