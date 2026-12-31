package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.GenericGameEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Sprinting uses a shorter mob detection range and keeps Umbral Form while nobody spots the runner. */
public final class BlurSprint extends PairAbility<BlurSprint.Config> {
  private static final Id STEP = Id.minecraft("step");
  private static final StealthCore.Conceal RUN = new StealthCore.Conceal(true, true, 0.5D, 0D, true);
  private Subscription conceal = Subscription.NONE;
  private static final Id CUE = Id.adapt("agility/blur_lost");
  private static final Id CUE_TRAIL = Id.adapt("agility/blur_trail");
  private static final long LOST_TICKS = 2L;
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();
  private final Map<UUID, FxAttach> blurred = playerState();

  public BlurSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  protected void onRuntimeActivated() {
    conceal = StealthCore.concealment(getId(), (PlayerRef player) ->
        player.isSprinting() && getActiveLevel(player) > 0 ? RUN : null);
  }

  @Override
  public void unregister() {
    conceal.cancel();
    for (UUID id : Set.copyOf(blurred.keySet())) {
      stop(id);
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blurBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().watchByLevel, level), 0), 2);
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
    if (level > 0 && !LoseTarget.seesThrough(mob) && AgilityMoves.atTopSpeed(player)
        && mob.location().position().distanceSquared(player.location().position()) > blur * blur) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(GenericGameEvent e) {
    if (STEP.equals(e.gameEvent()) && e.entity() instanceof PlayerRef player
        && player.isSprinting() && getActiveLevel(player) > 0) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    sprint(e.player(), e.player().isSprinting());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    sprint(e.player(), e.isSprinting());
  }

  private void sprint(PlayerRef player, boolean sprinting) {
    UUID id = player.uuid();
    int level = sprinting ? getActiveLevel(player) : 0;
    if (level <= 0) {
      stop(id);
    } else if (!blurred.containsKey(id)) {
      UmbralForm form = owned(UmbralForm.ID, UmbralForm.class);
      if (form != null) {
        form.allowMoving(id, byLevel(getConfig().watchByLevel, level));
      }
      blurred.put(id, Fx.attachOwn(this, player, AgilityMoves.cue(CUE_TRAIL, this), FxKind.AESTHETIC));
      HudStatus.toggle(id, this, true);
    }
  }

  private void stop(UUID id) {
    FxAttach trail = blurred.remove(id);
    if (trail != null) {
      trail.end();
      HudStatus.clear(id, this, HudGlyph.TOGGLE);
      UmbralForm form = owned(UmbralForm.ID, UmbralForm.class);
      if (form != null) {
        form.allowMoving(id, 0D);
      }
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    stop(player.uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stop(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    stop(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    stop(e.player().uuid());
  }

  @LearnerOnly(Actor.VICTIM)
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
    if (!(use.target() instanceof MobRef shooter) || LoseTarget.seesThrough(shooter) || shooter.target() == null
        || !shooter.target().uuid().equals(use.player().uuid())) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(shooter, () -> {
      if (shooter.target() != null && shooter.target().uuid().equals(use.player().uuid())) {
        LoseTarget.dropOwned(shooter);
        LostTargetGoal.start(shooter, getConfig().searchTicks);
      }
    });
    PlayerRef player = use.player();
    FxAttach lost = Fx.attachOwn(this, player, AgilityMoves.cue(CUE, this), FxKind.AESTHETIC);
    if (lost.active()) {
      AdaptApi.scheduler().runEntity(player, lost::end, LOST_TICKS);
    } else {
      fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player).sound(Sounds.BLOCK_WOOL_STEP, 0.25F, 1.4F);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sprint with quieter steps and keep Umbral Form while unseen. Dodging a shot can lose its shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Watcher radius for Umbral Form while running, in blocks.", impact = "Higher values check for more witnesses.")
    double[] watchByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Distance past which mobs cannot start targeting you at top speed, at levels 1, 2 and 3, in blocks.", impact = "Lower values hide you from closer mobs.")
    double[] blurBlocksByLevel = {20D, 16D, 12D};
    @ConfigDoc(value = "Ticks a shooter that lost you looks around for you.", impact = "Higher values keep it searching longer.")
    int searchTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
