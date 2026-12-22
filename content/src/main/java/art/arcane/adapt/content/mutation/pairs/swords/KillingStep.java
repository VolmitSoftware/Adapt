package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.api.input.Subscription;

/**
 * Swords leading Rift, second ability: a sword kill readies a free blink for a few seconds; sneak to blink the way you
 * look, landing as Rift Blink lands.
 */
public final class KillingStep extends PairAbility<KillingStep.Config> {
  private final Map<UUID, Long> readyUntil = new ConcurrentHashMap<>();
  private final KernelGrants step = new KernelGrants(SwordsDeclarations.KERNEL_KILLING_STEP,
      (PlayerRef player) -> getActiveLevel(player) > 0 ? MotionTuning.ofLevel(getActiveLevel(player)) : null)
      .onAct((PlayerRef player, MotionResult result) -> readyUntil.remove(player.uuid()));
  private Subscription stepKey = Subscription.NONE;

  public KillingStep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(RiftBlink.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().readyMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || SwordsKit.level(killer, RiftBlink.ID) <= 0) {
      return;
    }
    fire(killer, null, killer.location(), false);
  }

  @Override
  protected void onRuntimeActivated() {
    stepKey = BindingRoute.on(this, SwordsDeclarations.BIND_KILLING_STEP, (PlayerRef p) -> activate(p));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      return;
    }
    if (!BindingRoute.vanilla(e.player(), SwordsDeclarations.BIND_KILLING_STEP)) {
      return;
    }
    activate(e.player());
  }

  private void activate(PlayerRef player) {
    if (readyUntil.isEmpty() || step.granted(player)) {
      return;
    }
    Long until = readyUntil.get(player.uuid());
    if (until == null || until < System.currentTimeMillis() || getActiveLevel(player) <= 0) {
      return;
    }
    if (blink(player)) {
      readyUntil.remove(player.uuid(), until);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    readyUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long readyMillis = byLevel(getConfig().readyMillisByLevel, use.level());
    readyUntil.put(player.uuid(), System.currentTimeMillis() + readyMillis);
    step.sync(player);
    if (step.charge(player, 1)) {
      AdaptApi.scheduler().runEntity(player, () -> step.charge(player, 0), Math.max(1L, readyMillis / 50L));
    }
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.KILLING_STEP), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter emitter) -> emitter
        .particle(Particles.PORTAL, 16, 0.3D, 0.6D, 0.3D, 0.4D, 0D));
    return Outcome.INSTANT;
  }

  /** Blinks the player the way they look; false when no safe spot lies within reach. */
  boolean blink(PlayerRef player) {
    Loc destination = RiftBlinkPath.find(player, player.location().direction(), new RiftBlinkPath.Shape(
        getConfig().blinkDistance, getConfig().minDistance, (double verticalAim) -> false, RiftBlink.Targeting.DISTANCE,
        RiftBlink.Landing.SERVER, 3, 2));
    if (destination == null) {
      return false;
    }
    Loc origin = player.location();
    destination = RiftBlink.admitPredicted(this, player, origin, destination);
    if (destination == null || !RiftBlinkPath.isSafeDestination(destination, player.height())) {
      return false;
    }
    RiftTeleports.blinking(player, destination);
    player.teleport(destination, TeleportCause.PLUGIN);
    RiftBlink.departFx(this, player, origin, destination);
    return true;
  }

  @Override
  public void unregister() {
    stepKey.cancel();
    step.close();
    super.unregister();
  }

  @ConfigDescription("A sword kill readies a free blink for a few seconds; sneak to blink the way you look.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the free blink stays ready after a kill, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values give more time to pick the next target.")
    long[] readyMillisByLevel = {5000L, 7500L, 10_000L};
    @ConfigDoc(value = "Farthest the free blink carries you, in blocks.", impact = "Higher values close bigger gaps.")
    double blinkDistance = 8D;
    @ConfigDoc(value = "Shortest blink worth taking, in blocks.", impact = "Higher values skip short hops.")
    double minDistance = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4000L};
    }
  }
}
