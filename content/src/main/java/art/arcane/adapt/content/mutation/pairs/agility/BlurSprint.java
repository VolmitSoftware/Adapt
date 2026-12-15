package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import java.util.UUID;
import java.util.Map;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Stealth, first ability: at Slipstream's top speed, mobs beyond a set distance cannot start targeting
 * you, and a shot you sidestep can make its shooter lose you.
 */
public final class BlurSprint extends PairAbility<BlurSprint.Config> {
  private static final Id CUE = Id.adapt("agility/blur_lost");
  private static final long BLUR_REFRESH_TICKS = 20L;
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();
  private final Map<UUID, Long> blurredAt = playerState();

  public BlurSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blurBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob)) {
      return;
    }
    LivingRef current = mob.target();
    if (current != null && current.uuid().equals(player.uuid())) {
      return;
    }
    int level = getActiveLevel(player);
    double blur = byLevel(getConfig().blurBlocksByLevel, Math.max(1, level));
    if (level > 0 && AgilityMoves.atTopSpeed(player)
        && mob.location().position().distanceSquared(player.location().position()) > blur * blur) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!LayerPort.current().available()) {
      return;
    }
    PlayerRef player = e.player();
    boolean blurred = getActiveLevel(player) > 0 && AgilityMoves.atTopSpeed(player);
    Long at = blurredAt.get(player.uuid());
    long now = AgilityMoves.now();
    if (blurred && (at == null || now - at >= BLUR_REFRESH_TICKS)) {
      blurredAt.put(player.uuid(), now);
      LayerPort.current().show(player, LayerSpec.of(AgilityMotionIds.LAYER_BLUR).forTicks((int) BLUR_REFRESH_TICKS + 10));
    } else if (!blurred && at != null) {
      blurredAt.remove(player.uuid());
      LayerPort.current().hide(player, AgilityMotionIds.LAYER_BLUR);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      dodges.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    ProjectileRef shot = dodges.dodged(e);
    if (shot != null && shot.shooter() instanceof MobRef shooter && e.entity() instanceof PlayerRef player) {
      fire(player, shooter, shooter.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof MobRef shooter) || shooter.target() == null
        || !shooter.target().uuid().equals(use.player().uuid())) {
      return Outcome.MISSED;
    }
    LoseTarget.drop(shooter);
    LostTargetGoal.start(shooter, getConfig().searchTicks);
    cue(shooter.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).entity("runner", use.player().uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, 0.09D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("At top run speed, far mobs cannot start targeting you, and a sidestepped shot can lose its shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Distance past which mobs cannot start targeting you at top speed, at levels 1, 2 and 3, in blocks.", impact = "Lower values hide you from closer mobs.")
    double[] blurBlocksByLevel = {20D, 16D, 12D};
    @ConfigDoc(value = "Ticks a shooter that lost you looks around for you.", impact = "Higher values keep it searching longer.")
    int searchTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
