package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RunningUse;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Agility, third ability: drawing a bow no longer slows you. The Adapt client keeps a share of your
 * speed through the draw (and the sprint at the top level); a vanilla client gets a small speed modifier for the draw
 * alone. Arrows loosed faster than a walk fly faster.
 */
public final class RunningRelease extends PairAbility<RunningRelease.Config> {
  /** Vanilla's share of movement speed kept while using an item. */
  static final double VANILLA_USE_SHARE = 0.2D;
  static final String SPEED_SLOT = "draw";
  private final RunningUse runs = new RunningUse(playerState());
  private final Map<UUID, Volley> volleys = playerState();
  private final Map<UUID, PlayerRef> sped = new ConcurrentHashMap<>();
  private final Map<UUID, FxAttach> strides = new ConcurrentHashMap<>();

  public RunningRelease(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    MotionLedger.onReset(this, (RunningRelease self, PlayerRef player) -> RangedFidelity.resyncHands(player,
        () -> self.predict(player, self.getActiveLevel(player))));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keepSpeedByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().keepSprintLevel), 2);
    statLore(v, Format.pc(byLevel(getConfig().releaseSpeedBonusByLevel, level), 0), 3);
  }

  @Override
  public void unregister() {
    MotionGrant.of(RangedFidelity.KERNEL_RUNNING_RELEASE).clear(getId());
    for (PlayerRef player : sped.values()) {
      slow(player);
    }
    for (UUID id : strides.keySet()) {
      endStride(id);
    }
    super.unregister();
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    predict(player, level);
    if (level <= 0) {
      settle(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    predict(e.player(), getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    settle(e.player());
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    settle(e.player());
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    settle(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    settle(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    settle(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    settle(e.player());
  }

  /**
   * Grants the use stride to an Adapt client at the level's kept share, armed while a bow or crossbow is in hand, or
   * withdraws it; true when the client runs it.
   */
  boolean predict(PlayerRef player, int level) {
    MotionGrant grant = MotionGrant.of(RangedFidelity.KERNEL_RUNNING_RELEASE);
    if (level <= 0 || !RangedFidelity.predicts(player)) {
      grant.sync(player, getId(), MotionTuning.ofLevel(0));
      return false;
    }
    grant.sync(player, getId(), new MotionTuning(level, Map.of(
        "share", byLevel(getConfig().keepSpeedByLevel, level),
        "sprint", level >= getConfig().keepSprintLevel ? 1D : 0D)));
    grant.arm(player, RangedFidelity.holdsLauncher(player));
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    runs.mark(e, (PlayerInteractEvent use) -> ShotFilter.launcher(getConfig().launchers, use.item()));
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, e.item())) {
      return;
    }
    strides.computeIfAbsent(player.uuid(), (UUID ignored) -> Fx.attachForClients(this, player,
        FxCue.of(RangedPairCues.RUNNING_RELEASE_STRIDE), FxKind.AESTHETIC, player));
    if (!RangedFidelity.predicts(player)) {
      sped.put(player.uuid(), player);
      AdaptAttributeService.get().apply(player, getId().toString(), SPEED_SLOT, Attributes.MOVEMENT_SPEED,
          fallbackSpeed(level), AttributeOperation.ADD_MULTIPLIED_TOTAL);
    }
  }

  /** The vanilla-client draw speed modifier: the kept share over vanilla's, capped so a skipped slowdown stays a sprint. */
  double fallbackSpeed(int level) {
    double wanted = (byLevel(getConfig().keepSpeedByLevel, level) / VANILLA_USE_SHARE) - 1D;
    return Math.max(0D, Math.min(getConfig().fallbackSpeedCap, wanted));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null) {
      return;
    }
    settle(player);
    if (getActiveLevel(player) <= 0) {
      return;
    }
    double speed = releaseSpeed(player);
    if (speed > getConfig().walkSpeed) {
      fire(player, null, player.location(), false, e);
    }
  }

  /** The faster of the ground speed now and the run the draw began at; a crossbow's multishot shares one volley. */
  private double releaseSpeed(PlayerRef player) {
    long now = AdaptApi.clock().tick();
    RunningUse.Start start = runs.take(player);
    Volley last = volleys.get(player.uuid());
    if (start == null && last != null && last.tick() == now) {
      start = last.start();
    }
    if (start != null) {
      volleys.put(player.uuid(), new Volley(now, start));
    }
    Vec3 moved = player.movement();
    double ground = Math.sqrt((moved.x() * moved.x()) + (moved.z() * moved.z()));
    return Math.max(ground, start == null ? 0D : start.speed());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ProjectileRef arrow = ArrowShots.arrow(shot);
    arrow.setVelocity(arrow.velocity().multiply(1D + byLevel(getConfig().releaseSpeedBonusByLevel, use.level())));
    Loc hand = FxAnchors.hand(player, shot.hand());
    Vec3 direction = arrow.velocity().normalize();
    Vec3 tail = hand.position().subtract(direction.multiply(0.8D));
    cue(hand, new FxCue(RangedPairCues.RUNNING_RELEASE, FxArgs.builder().vector("direction", direction).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .line(Particles.dust(SkillMaterial.RANGED_FLETCHING, 0.5F), tail.x(), tail.y(), tail.z(), 4)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.3F, 1.9F));
    return Outcome.INSTANT;
  }

  /** Ends the draw's speed modifier and heel dust: the draw ended one way or another. */
  private void settle(PlayerRef player) {
    if (sped.remove(player.uuid()) != null) {
      slow(player);
    }
    endStride(player.uuid());
  }

  private void slow(PlayerRef player) {
    AdaptAttributeService.get().remove(player, getId().toString(), SPEED_SLOT, Attributes.MOVEMENT_SPEED);
  }

  private void endStride(UUID id) {
    FxAttach stride = strides.remove(id);
    if (stride != null) {
      stride.end();
    }
  }

  private record Volley(long tick, RunningUse.Start start) {
  }

  @ConfigDescription("Drawing a bow no longer slows you down, and arrows loosed on the run fly faster. Full speed needs the Adapt client.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of your movement speed the Adapt client keeps while drawing, at levels 1, 2 and 3. Vanilla keeps 0.2.", impact = "Higher values let you run faster with the string drawn.")
    double[] keepSpeedByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Least level at which starting a draw no longer drops your sprint on the Adapt client.", impact = "Lower values keep the sprint from an earlier level.")
    int keepSprintLevel = 3;
    @ConfigDoc(value = "Largest movement speed bonus a vanilla client gets while drawing, as a share of its speed.", impact = "Higher values speed vanilla clients more, and a client that skips the draw slowdown runs faster too.")
    double fallbackSpeedCap = 0.3D;
    @ConfigDoc(value = "Extra arrow speed for a shot loosed faster than a walk, at levels 1, 2 and 3.", impact = "Higher values make running shots fly faster.")
    double[] releaseSpeedBonusByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Ground speed, in blocks per tick, a shot has to beat to count as loosed on the run. A walk is about 0.22.", impact = "Lower values let slower shots gain speed.")
    double walkSpeed = 0.22D;
  }
}
