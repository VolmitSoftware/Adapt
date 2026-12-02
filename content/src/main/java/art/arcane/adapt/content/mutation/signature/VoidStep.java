package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Stealth leading Rift, first ability: soon after a blink, an empty-handed right-click on a
 * creature that cannot see you Shadow Steps behind it without a Smoke Pellet, at your Phantom Decoy's range and under
 * Shadow Step's own cooldown; and Phase Step blinks leave no particles while no mob hunts you.
 */
public final class VoidStep extends Signature<VoidStep.Config> {
  private static final Rgb VOID_WISP = new Rgb(92, 70, 150);
  private static final double AIM_RANGE = 16.0D;
  private final Map<UUID, Long> blinkedAt = new ConcurrentHashMap<>();
  private final Predicate<PlayerRef> quietBlink = this::unhunted;
  private Subscription stepKey = Subscription.NONE;

  public VoidStep(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crying_obsidian"));
    PhaseStep.quietWhile(quietBlink);
  }

  @Override
  public void unregister() {
    stepKey.cancel();
    PhaseStep.stopQuiet(quietBlink);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(blinkWindowMillis(level), 1), 1);
  }

  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    if (e.cause() == TeleportCause.PLUGIN && RiftTeleports.byRift(e) && getActiveLevel(e.player()) > 0) {
      blinkedAt.put(e.player().uuid(), System.currentTimeMillis());
      openWindow(e.player());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof MobRef target)
        || !BindingRoute.vanilla(player, StealthDeclarations.SHADOW_STEP)) {
      return;
    }
    ItemRef held = player.inventory().mainHand();
    if ((held == null || held.isEmpty() || held.type().isAir()) && step(player, target)) {
      e.setCancelled(true);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    stepKey = BindingRoute.on(this, StealthDeclarations.SHADOW_STEP, this::aimed);
  }

  private void aimed(PlayerRef player) {
    Loc eye = player.eyeLocation();
    EntityRef target = player.world().rayTraceEntity(eye.position(), eye.direction(), AIM_RANGE, 0.3D,
        (EntityRef entity) -> entity instanceof MobRef);
    if (target instanceof MobRef mob) {
      step(player, mob);
    }
  }

  private boolean step(PlayerRef player, MobRef target) {
    Long blinked = blinkedAt.get(player.uuid());
    if (blinked == null) {
      return false;
    }
    if (System.currentTimeMillis() - blinked > blinkWindowMillis(getActiveLevel(player))) {
      blinkedAt.remove(player.uuid(), blinked);
      return false;
    }
    if (!ShadowSteps.unseenBy(this, player, target) || !fire(player, target, target.location(), false)) {
      return false;
    }
    blinkedAt.remove(player.uuid());
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    blinkedAt.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PhantomDecoy step = ShadowSteps.shadowStep(this);
    int decoyLevel = step == null ? 0 : step.getActiveLevel(use.player());
    return target != null && decoyLevel > 0 && step.stepBehind(use.player(), target, decoyLevel, true)
        ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Outlines the mobs that cannot see the player and drains the window ring on the HUD, where clients draw them. */
  private void openWindow(PlayerRef player) {
    int ticks = (int) (blinkWindowMillis(getActiveLevel(player)) / 50L);
    if (!MarkPort.current().renders(player)) {
      return;
    }
    cue(player.location(), new FxCue(AdaptIds.Cues.STEALTH_VOID_STEP, FxArgs.builder().integer("ticks", ticks)
        .flag("quiet", unhunted(player)).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
        });
    for (EntityRef nearby : StealthCore.nearbyEntities(player.location(), getConfig().huntRadius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      if (ShadowSteps.unseenBy(this, player, (MobRef) nearby)) {
        UnarmedFx.outline("stealth/void_step", player, nearby, VOID_WISP, ticks);
      }
    }
  }

  long blinkWindowMillis(int level) {
    return Math.round(PairAbility.scaled(level, getMaxLevel(), getConfig().blinkWindowMillisAtFirstLevel,
        getConfig().blinkWindowMillisAtTopLevel));
  }

  private boolean unhunted(PlayerRef player) {
    return getActiveLevel(player) > 0 && !StealthSmoke.hunted(player, getConfig().huntRadius);
  }

  @ConfigDescription("Soon after a blink, Shadow Step needs no Smoke Pellet, and unhunted blinks leave no particles.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Time after a blink in which Shadow Step needs no pellet at level 1, in milliseconds.", impact = "Higher values give more time to pick a target.")
    double blinkWindowMillisAtFirstLevel = 3_000D;
    @ConfigDoc(value = "Time after a blink in which Shadow Step needs no pellet at the top level, in milliseconds.", impact = "Higher values give more time to pick a target.")
    double blinkWindowMillisAtTopLevel = 5_000D;
    @ConfigDoc(value = "Reach in blocks within which a mob targeting you counts as seeing your blink.", impact = "Higher values make quiet blinks rarer.")
    double huntRadius = 16D;
  }
}
