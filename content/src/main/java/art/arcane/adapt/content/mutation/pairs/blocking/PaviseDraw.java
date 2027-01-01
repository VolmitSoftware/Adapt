package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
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
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blocking leading Ranged, first ability: while you draw a bow or charge a crossbow with a shield in the off hand, the
 * shield blocks hits from the front. A shot that strikes the guard early in the draw goes back at its shooter, and each
 * hit blocked during a draw makes the next arrow a full-power critical shot.
 */
public final class PaviseDraw extends ShieldAbility<PaviseDraw.Config> {
  private static final Id BOW = Id.minecraft("bow");
  private static final Id CROSSBOW = Id.minecraft("crossbow");
  private static final Id CREAK = Id.minecraft("item.crossbow.loading_middle");
  private static final Set<DamageCause> GUARDED = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  private static final int STAGE_BLOCK = 0;
  private static final int STAGE_RETURN = 1;
  private static final int STAGE_LOOSE = 2;
  private final Map<UUID, Long> draws = playerState();
  private final Map<UUID, Long> primed = playerState();
  private final Map<UUID, Long> disabledUntil = playerState();
  private final BlockingMirror mirror = new BlockingMirror(this, "pavise-draw-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> {
      });

  public PaviseDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"), Hook.BLOCK);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
    TemperedAegis.yieldRestore(getId(), (PlayerRef p) -> disabledUntil.getOrDefault(p.uuid(), 0L) > AdaptApi.clock().millis());
  }

  @Override
  public void unregister() {
    mirror.close();
    TemperedAegis.yieldRestore(getId(), null);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().returnWindowMillis, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  /** Whether the player is drawing a bow or charging a crossbow right now; a loaded crossbow is not in use. */
  static boolean drawing(PlayerRef p) {
    ItemRef active = p.activeItem();
    return active != null && !active.isEmpty() && (BOW.equals(active.type()) || CROSSBOW.equals(active.type()));
  }

  private static long now() {
    return AdaptApi.clock().millis();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  @ReceiveCancelledEvents
  public void drawStarted(PlayerInteractEvent e) {
    ItemRef item = e.item();
    PlayerRef p = e.player();
    if (!e.startsItemUse() || e.hand() != Hand.MAIN_HAND || item == null || item.isEmpty()
        || !(BOW.equals(item.type()) || CROSSBOW.equals(item.type())) || getActiveLevel(p) <= 0) {
      return;
    }
    draws.put(p.uuid(), now());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void drawStopped(PlayerStopUsingItemEvent e) {
    if (BOW.equals(e.item().type()) || CROSSBOW.equals(e.item().type())) {
      draws.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void drawSwapped(PlayerItemHeldEvent e) {
    draws.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void guard(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !GUARDED.contains(e.cause()) || p.isBlocking()
        || getActiveLevel(p) <= 0 || !drawing(p) || !usable()) {
      return;
    }
    ItemRef shield = p.inventory().offHand();
    if (!BlockingShields.isShield(shield) || p.hasCooldown(BlockingShields.SHIELD) || p.hasCooldown(shield.type())
        || shield.maxDamage() - shield.damage() <= 1 || !BlockingShields.inFront(p, e.damager())) {
      return;
    }
    if (e.damager() instanceof LivingRef attacker && ItemKinds.isAxe(attacker.equipment(EquipmentSlot.MAIN_HAND))) {
      p.setCooldown(shield.type(), getConfig().axeDisableTicks);
      disabledUntil.put(p.uuid(), now() + getConfig().axeDisableTicks * 50L);
      return;
    }
    e.setCancelled(true);
    boolean returned = e.damager() instanceof ProjectileRef shot && sendBack(p, shot);
    ShieldAbility.Guard.blockedFromArc(this, p, e);
    LivingRef attacker = BlockingParry.attacker(e.damager());
    fire(p, attacker, p.location(), Mutations.farmed(p, attacker), new Blocked(returned));
  }

  /** Sends a shot that struck the guard in the first moments of the draw back at its shooter. */
  private boolean sendBack(PlayerRef p, ProjectileRef shot) {
    Long started = draws.get(p.uuid());
    EntityRef shooter = shot.shooter();
    if (started == null || now() - started > getConfig().returnWindowMillis || BlockingMirror.reflected(shot)
        || shooter == null || shooter.uuid().equals(p.uuid())
        || (shooter instanceof LivingRef target && !canDamageTarget(p, target))) {
      return false;
    }
    return mirror.reflect(p, shot, new BlockingMirror.Shot(1D, 1D, 0L, getConfig().minReturnSpeedSquared, getConfig().fallbackSpeed));
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (drawing(defender) && getActiveLevel(defender) > 0) {
      primed.put(defender.uuid(), now() + getConfig().primedMillis);
    }
  }

  private record Blocked(boolean returned) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Blocked blocked = context(Blocked.class);
    PlayerRef p = use.player();
    addStat(p, blocked != null && blocked.returned() ? "blocking.pavise-draw.returned" : "blocking.pavise-draw.blocked", 1);
    cue(p, blocked != null && blocked.returned() ? STAGE_RETURN : STAGE_BLOCK);
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void loosed(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef p)) {
      return;
    }
    draws.remove(p.uuid());
    Long until = primed.get(p.uuid());
    if (until == null || e.isCancelled() || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, arrow)) {
      return;
    }
    primed.remove(p.uuid());
    if (now() > until || getActiveLevel(p) <= 0 || !usable()) {
      return;
    }
    Vec3 velocity = arrow.velocity();
    double speed = velocity.length();
    double full = arrow.shotFromCrossbow() ? getConfig().fullCrossbowSpeed : getConfig().fullBowSpeed;
    if (speed > 1.0E-3D && speed < full) {
      arrow.setVelocity(velocity.multiply(full / speed));
    }
    arrow.setCritical(true);
    arrow.setDamage(arrow.damage() * (1D + byLevel(getConfig().bonusByLevel, getActiveLevel(p))));
    addStat(p, "blocking.pavise-draw.critical-shots", 1);
    cue(p, STAGE_LOOSE);
  }

  private void cue(PlayerRef p, int stage) {
    GuardFx.cue(this, p, BlockingDeclarations.CUE_PAVISE_DRAW, FxArgs.builder().integer("stage", stage)
            .vector("direction", GuardFx.level(p)).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> {
          Vec3 rim = GuardedSip.rimOffset(p);
          if (stage == STAGE_LOOSE) {
            fallback.particle(Particles.CRIT, 8, rim.x(), rim.y(), rim.z(), 0.15D, 0.1D).sound(Sounds.ENTITY_ARROW_SHOOT, 0.6F, 1.4F);
          } else {
            fallback.particle(Particles.CRIT, 4, rim.x(), rim.y(), rim.z(), 0.2D, 0.05D).sound(CREAK, 0.7F, 1.2F);
          }
        });
  }

  @ConfigDescription("Drawing a bow or charging a crossbow with a shield in the off hand guards the front, sends early hits back and sharpens the next arrow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds from the start of a draw in which a shot that hits the guard is sent back at its shooter.", impact = "Higher values return more shots.")
    long returnWindowMillis = 300L;
    @ConfigDoc(value = "Extra damage of the arrow loosed after a blocked hit, at levels 1, 2 and 3.", impact = "Higher values make the answering arrow hit harder.")
    double[] bonusByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Milliseconds a blocked hit keeps the next arrow primed.", impact = "Higher values give more time to answer.")
    long primedMillis = 20_000L;
    @ConfigDoc(value = "Ticks an axe hit takes the shield out, as vanilla disables a shield.", impact = "Higher values punish axe hits longer.")
    int axeDisableTicks = 100;
    @ConfigDoc(value = "Launch speed of a full bow draw, in blocks per tick.", impact = "The primed arrow leaves at least this fast.")
    double fullBowSpeed = 3D;
    @ConfigDoc(value = "Launch speed of a crossbow shot, in blocks per tick.", impact = "The primed arrow leaves at least this fast.")
    double fullCrossbowSpeed = 3.15D;
    @ConfigDoc(value = "Squared speed under which a returned shot is aimed along the shield instead.", impact = "Higher values aim slow shots along your look.")
    double minReturnSpeedSquared = 0.08D;
    @ConfigDoc(value = "Speed of a returned shot that has to be aimed along the shield, in blocks per tick.", impact = "Higher values send slow shots back faster.")
    double fallbackSpeed = 1.2D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
  }
}
