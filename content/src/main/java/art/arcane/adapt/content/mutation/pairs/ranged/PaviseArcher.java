package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Blocking, first ability: while you draw a bow or load a crossbow with a shield in the off hand, the
 * shield covers the front arc. Mob shots are stopped in full, melee is softened, and player shots are stopped once per
 * rest. The draw start counts as Mirror Guard's shield raise.
 */
public final class PaviseArcher extends PairAbility<PaviseArcher.Config> {
  private static final Set<DamageCause> MELEE = Set.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK);
  private static final double MILLIS_PER_TICK = 50D;
  /** The hit each player last had softened, so Bash Shot can tell a covered blow from an unguarded one. */
  private static final Map<UUID, Long> COVERED = new ConcurrentHashMap<>();
  /** The tick each player's rest from a blocked player shot ends on. */
  private final Map<UUID, Long> rests = playerState();
  /** The epoch millisecond each player began the current draw. */
  private final Map<UUID, Long> draws = playerState();

  public PaviseArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    COVERED.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().meleeReductionByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().restMillisByLevel, level), 2), 2);
    statLore(v, Format.f(getConfig().frontArcDegrees, 0), 3);
  }

  /** Whether {@code hit} was a melee blow Pavise Archer softened for {@code player}. */
  static boolean covered(PlayerRef player, EntityDamageByEntityEvent hit) {
    Long dispatch = COVERED.get(player.uuid());
    return dispatch != null && dispatch == hit.dispatchId();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !launcher(e.item()) || getActiveLevel(e.player()) <= 0
        || !BlockingShields.isShield(e.player().inventory().offHand())) {
      return;
    }
    long now = System.currentTimeMillis();
    draws.put(e.player().uuid(), now);
    MirrorGuard.raisedAt(e.player(), now);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    COVERED.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || !ArrowShots.drawingLauncher(player)
        || !shielded(player)) {
      return;
    }
    if (e.damager() instanceof ProjectileRef arrow && e.cause() == DamageCause.PROJECTILE) {
      projectile(player, arrow, e);
    } else if (e.damager() instanceof LivingRef attacker && MELEE.contains(e.cause())
        && !attacker.uuid().equals(player.uuid())) {
      melee(player, attacker, e);
    }
  }

  private void projectile(PlayerRef player, ProjectileRef arrow, EntityDamageByEntityEvent e) {
    EntityRef shooter = arrow.shooter();
    if (arrow.pierceLevel() > 0 || (shooter != null && shooter.uuid().equals(player.uuid()))
        || !inArc(player, towardSource(player, arrow))) {
      return;
    }
    if (shooter instanceof PlayerRef && AdaptApi.clock().tick() < rests.getOrDefault(player.uuid(), 0L)) {
      return;
    }
    fire(player, shooter, player.location(), false, new Cover(e, false, false));
  }

  private void melee(PlayerRef player, LivingRef attacker, EntityDamageByEntityEvent e) {
    if (!inArc(player, attacker.location().position().subtract(player.location().position()))) {
      return;
    }
    boolean axe = ItemKinds.isAxe(attacker.equipment(EquipmentSlot.MAIN_HAND));
    fire(player, attacker, player.location(), false, new Cover(e, true, axe));
  }

  @Override
  public Outcome run(BlockUse use) {
    Cover cover = context(Cover.class);
    if (cover == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityDamageByEntityEvent hit = cover.hit();
    Loc shield = FxAnchors.shield(player, Hand.OFF_HAND);
    if (cover.melee()) {
      double before = hit.damage();
      hit.setDamage(before * (1D - byLevel(getConfig().meleeReductionByLevel, use.level())));
      BlockingShields.wear(this, player, Math.max(1, (int) Math.ceil(before - hit.damage())));
      COVERED.put(player.uuid(), hit.dispatchId());
      if (cover.axe()) {
        player.setCooldown(player.inventory().offHand().type(), getConfig().axeDisableTicks);
      }
      addStat(player, "ranged.pavise-archer.blows-softened", 1);
    } else {
      long rest = byLevel(getConfig().restMillisByLevel, use.level());
      if (hit.damager() instanceof ProjectileRef arrow && arrow.shooter() instanceof PlayerRef) {
        rests.put(player.uuid(), AdaptApi.clock().tick() + Math.round(rest / MILLIS_PER_TICK));
        HudStatus.cooldown(player, this, rest);
      }
      if (!mirrored(player, hit)) {
        hit.setCancelled(true);
      }
      ShieldAbility.Guard.blockedFromArc(this, player, hit);
      addStat(player, "ranged.pavise-archer.shots-blocked", 1);
    }
    Vec3 facing = player.location().direction();
    cue(shield, new FxCue(RangedFidelity.CUE_PAVISE_ARCHER, FxArgs.builder().vector("direction", facing)
            .flag("melee", cover.melee()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(Particles.CRIT, 4, 0, 0, 0, 0.1D, 0.02D));
    return Outcome.QUIET;
  }

  /** Mirror Guard's own return for a shot that lands within its window of the draw start; true once it negated it. */
  private boolean mirrored(PlayerRef player, EntityDamageByEntityEvent hit) {
    MirrorGuard guard = PairAbility.owned(MirrorGuard.ID, MirrorGuard.class);
    Long start = draws.get(player.uuid());
    if (guard == null || start == null || System.currentTimeMillis() - start > guard.windowMillis(player)) {
      return false;
    }
    guard.blocked(player, hit);
    return hit.isCancelled();
  }

  private boolean shielded(PlayerRef player) {
    ItemRef shield = player.inventory().offHand();
    return BlockingShields.isShield(shield) && !player.hasCooldown(BlockingShields.SHIELD)
        && !player.hasCooldown(shield.type()) && shield.maxDamage() - shield.damage() > 1;
  }

  private static boolean launcher(ItemRef item) {
    return ArrowShots.holds(item, ArrowShots.BOW) || ArrowShots.holds(item, ArrowShots.CROSSBOW);
  }

  /** Which way a shot came from: back along its flight, or toward its shooter when it hangs still. */
  private static Vec3 towardSource(PlayerRef player, ProjectileRef arrow) {
    Vec3 back = arrow.velocity().withY(0D).multiply(-1D);
    if (back.lengthSquared() > 1.0E-6D) {
      return back;
    }
    EntityRef origin = arrow.shooter() != null ? arrow.shooter() : arrow;
    return origin.location().position().subtract(player.location().position());
  }

  private boolean inArc(PlayerRef player, Vec3 toSource) {
    Vec3 look = player.location().direction().withY(0D);
    Vec3 away = toSource.withY(0D);
    if (look.lengthSquared() < 1.0E-6D || away.lengthSquared() < 1.0E-6D) {
      return false;
    }
    return look.normalize().dot(away.normalize()) > Math.cos(Math.toRadians(getConfig().frontArcDegrees / 2D));
  }

  private record Cover(EntityDamageByEntityEvent hit, boolean melee, boolean axe) {
  }

  @ConfigDescription("While you draw a bow or load a crossbow with a shield in the off hand, the shield covers your front arc: mob shots are blocked, melee is softened, and player shots are blocked once per rest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the covered arc in front of you, in degrees.", impact = "Higher values cover more of your sides.")
    double frontArcDegrees = 120D;
    @ConfigDoc(value = "Share of a melee hit the shield takes while you draw, at levels 1, 2 and 3.", impact = "Higher values soften melee more.")
    double[] meleeReductionByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Milliseconds after a blocked player shot in which further player shots get through, at levels 1, 2 and 3. Mob shots are always blocked.", impact = "Higher values let more player shots through between blocks.")
    long[] restMillisByLevel = {1_500L, 1_250L, 1_000L};
    @ConfigDoc(value = "Ticks an axe hit takes the shield out after the blow it softens, as vanilla disables a shield.", impact = "Higher values punish axe hits longer.")
    int axeDisableTicks = 100;
  }
}
