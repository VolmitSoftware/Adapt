package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Agility, first ability: drawing a bow in the air slows your fall, up to a budget
 * per airtime, an arrow loosed in the air from at least half a draw flies as if fully drawn, and the first arrow hit
 * you land while airborne refills Skyrunner's mid-air charges once per airtime.
 */
public final class AirDraw extends Signature<AirDraw.Config> {
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final int HOLD_TICKS = 4;
  static final Id RELEASE_SOUND = Id.minecraft("block.wool.step");
  static final Id REFILL_SOUND = Id.minecraft("item.armor.equip_leather");
  private final Map<UUID, PlayerRef> drawing = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> spent = playerState();
  private final Map<UUID, ProjectileRef> shots = playerState();
  private final Map<UUID, Boolean> refreshed = playerState();
  private final Map<UUID, FxAttach> hovers = new ConcurrentHashMap<>();

  public AirDraw(MutationSlot slot) {
    super(slot);
    MotionLedger.onReset(this, (AirDraw self, PlayerRef player) -> RangedFidelity.resyncHands(player, () -> {
      if (self.getActiveLevel(player) > 0) {
        self.predict(player, self.getActiveLevel(player));
      }
    }));
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("phantom_membrane"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(budgetTicks(level) * 50D, 1), 1);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillis);
  }

  @Override
  public boolean hasTickDemand() {
    return !drawing.isEmpty();
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    predict(player, level);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    predict(e.player(), getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  /** Hands the slow fall to the player's client, which scales gravity while the draw is held in the air. */
  private boolean predict(PlayerRef player, int level) {
    return RangedFidelity.syncKernel(player, RangedFidelity.KERNEL_AIR_DRAW, level,
        Map.of("budget", (double) budgetTicks(Math.max(1, level))));
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (e.startsItemUse() && ShotFilter.launcher(getConfig().launchers, item) && getActiveLevel(player) > 0) {
      drawing.put(player.uuid(), player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !ShotFilter.launcher(getConfig().launchers, e.bow())
        || !(e.projectile() instanceof ProjectileRef arrow) || !ShotFilter.projectile(getConfig().projectiles, arrow)) {
      return;
    }
    drawing.remove(player.uuid());
    endHover(player.uuid());
    if (e.force() < getConfig().minimumDraw || player.isOnGround() || !airborne(player) || getActiveLevel(player) <= 0) {
      return;
    }
    shots.put(player.uuid(), arrow);
    fire(player, null, player.location(), false);
    shots.remove(player.uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef arrow) || !ShotFilter.projectile(getConfig().projectiles, arrow)
        || !(arrow.shooter() instanceof PlayerRef shooter) || !(e.entity() instanceof LivingRef victim)
        || victim.uuid().equals(shooter.uuid()) || refreshed.containsKey(shooter.uuid())
        || getActiveLevel(shooter) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(shooter, () -> refresh(shooter));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if ((!spent.isEmpty() || !refreshed.isEmpty() || !hovers.isEmpty()) && e.player().isOnGround()) {
      spent.remove(e.player().uuid());
      refreshed.remove(e.player().uuid());
      endHover(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drawing.remove(e.player().uuid());
    endHover(e.player().uuid());
  }

  @Override
  public void onTick() {
    for (PlayerRef player : drawing.values()) {
      AdaptApi.scheduler().runEntity(player, () -> hover(player));
    }
  }

  private void hover(PlayerRef player) {
    UUID id = player.uuid();
    ItemRef using = player.activeItem();
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isOnline() || !ShotFilter.launcher(getConfig().launchers, using)) {
      drawing.remove(id);
      endHover(id);
      return;
    }
    if (player.isOnGround()) {
      spent.remove(id);
      endHover(id);
      return;
    }
    int used = spent.getOrDefault(id, 0);
    if (!airborne(player) || used >= budgetTicks(level)) {
      endHover(id);
      return;
    }
    spent.put(id, used + 1);
    hovers.computeIfAbsent(id, (UUID ignored) -> Fx.attachForClients(this, player, FxCue.of(RangedFidelity.CUE_AIR_DRAW_HOVER),
        FxKind.AESTHETIC, player));
    if (RangedFidelity.predicts(player)) {
      return;
    }
    if (player.effect(SLOW_FALLING) == null || player.effect(SLOW_FALLING).durationTicks() <= HOLD_TICKS) {
      player.addEffect(EffectInstance.of(SLOW_FALLING, HOLD_TICKS, 0).withAmbient(true).withIcon(false));
      Potions.recordApplied(player, SLOW_FALLING);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = shots.get(use.player().uuid());
    if (arrow == null) {
      return Outcome.MISSED;
    }
    Vec3 velocity = arrow.velocity();
    double speed = velocity.length();
    if (speed > 1.0E-3 && speed < getConfig().fullDrawSpeed) {
      arrow.setVelocity(velocity.multiply(getConfig().fullDrawSpeed / speed));
    }
    arrow.setCritical(true);
    cue(use.player().location(), FxCue.of(RangedFidelity.CUE_AIR_DRAW), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.particle(Particles.CLOUD, 6, 0D, 0.1D, 0D, 0.3D, 0D).sound(RELEASE_SOUND, 0.4F, 1.3F));
    return Outcome.INSTANT;
  }

  /** Refills Skyrunner's charges for a shooter still in the air, once per airtime. */
  private void refresh(PlayerRef shooter) {
    if (shooter.isOnGround() || !airborne(shooter) || refreshed.containsKey(shooter.uuid())) {
      return;
    }
    Skyrunner skyrunner = PairAbility.owned(Id.adapt("agility/upgrade/skyrunner"), Skyrunner.class);
    if (skyrunner != null && skyrunner.refreshCharge(shooter)) {
      refreshed.put(shooter.uuid(), true);
      cue(shooter.location(), FxCue.of(RangedFidelity.CUE_AIR_DRAW_REFILL), FxPriority.GAMEPLAY, FxKind.AESTHETIC, shooter,
          (FxEmitter emitter) -> emitter.ring(Particles.CLOUD, 0.5D, 4, 0.05D).sound(REFILL_SOUND, 0.5F, 1.4F));
    }
  }

  /** Ends the streamers under {@code id}'s feet: the budget ran out, they landed, shot or stopped drawing. */
  private void endHover(UUID id) {
    FxAttach hover = hovers.remove(id);
    if (hover != null) {
      hover.end();
    }
  }

  private static boolean airborne(PlayerRef player) {
    GameMode mode = player.gameMode();
    return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !player.isFlying() && !player.isGliding()
        && !player.isSwimming() && !player.isInWater() && player.vehicle() == null;
  }

  int budgetTicks(int level) {
    return (int) Math.round(PairAbility.scaled(level, getMaxLevel(), getConfig().slowFallTicksAtFirstLevel,
        getConfig().slowFallTicksAtTopLevel));
  }

  @ConfigDescription("Drawing a bow in the air slows your fall, half-drawn arrows loosed in the air fly fully drawn, and an air hit refills Skyrunner's charges.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Ticks of slowed fall per airtime at level 1.", impact = "Higher values let you hang longer while drawing.")
    double slowFallTicksAtFirstLevel = 40;
    @ConfigDoc(value = "Ticks of slowed fall per airtime at the top level.", impact = "Higher values let you hang longer while drawing.")
    double slowFallTicksAtTopLevel = 80;
    @ConfigDoc(value = "Speed of a fully drawn arrow, in blocks per tick.", impact = "Higher values make air shots fly faster and hit harder.")
    double fullDrawSpeed = 3.0;
    @ConfigDoc(value = "Least draw an air shot needs to fly fully drawn, from 0 to 1. 0.5 is half a draw.", impact = "Higher values ask for longer draws before air shots get the boost.")
    double minimumDraw = 0.5;
    @ConfigDoc(value = "Cooldown after an air shot, in milliseconds.", impact = "Higher values space air shots further apart.")
    long cooldownMillis = 0;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
  }
}
