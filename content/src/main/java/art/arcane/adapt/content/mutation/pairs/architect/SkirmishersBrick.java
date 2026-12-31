package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Agility, second ability: a Brickbat thrown on the run hits harder the closer you are to
 * Slipstream's top speed, up to the level's multiplier at full speed or in the air after an Air Dash. A hit while you
 * are airborne hands back a Skyrunner charge and re-arms Air Dash, a few times per airtime.
 */
public final class SkirmishersBrick extends PairAbility<SkirmishersBrick.Config> {
  private static final Id KEY = Id.adapt("architect/skirmishers_brick");
  private final BrickbatHits hits = new BrickbatHits();
  private final Map<UUID, Integer> refunds = playerState();
  private final Map<UUID, Boolean> dashed = playerState();
  private Subscription throwWait = Subscription.NONE;
  private Subscription airDashes = Subscription.NONE;
  private Subscription skyDashes = Subscription.NONE;

  public SkirmishersBrick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    requires(ArchitectBrickbat.ID);
    BrickbatHits.onModded(KEY, this::seen);
    BrickbatHits.carriesMotion(KEY, (PlayerRef thrower) -> getActiveLevel(thrower) > 0 && moving(thrower));
    BrickbatHits.onLaunch(KEY, this::launched);
  }

  @Override
  protected void onRuntimeActivated() {
    throwWait.cancel();
    throwWait = ArchitectBrickbat.throwWaitFactor(KEY, (PlayerRef player) -> {
      if (getActiveLevel(player) <= 0) {
        return 1D;
      }
      double top = Math.clamp(getConfig().waitShareAtTop, 0.05D, 1D);
      return 1D - speedShare(player) * (1D - top);
    });
    airDashes = AgilityAirDash.onDash((PlayerRef player, Vec3 direction) -> dashed.put(player.uuid(), true));
    skyDashes = Skyrunner.onDash((PlayerRef player) -> dashed.put(player.uuid(), true));
  }

  @Override
  public void unregister() {
    throwWait.cancel();
    airDashes.cancel();
    skyDashes.cancel();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().topMultiplierByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().damageCap, 0), 2);
    statLore(v, getConfig().refundsPerAirtime, 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (RecentStep.grounded(player) && (refunds.containsKey(player.uuid()) || dashed.containsKey(player.uuid()))) {
      refunds.remove(player.uuid());
      dashed.remove(player.uuid());
    }
  }

  /** A punch Brickbat turned into a throw keeps the run: Slipstream's build-up holds through the swing. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void onThrow(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || !player.isSprinting() || !ArchitectBrickbat.throwable(player.inventory().mainHand())) {
      return;
    }
    Slipstream stream = owned(Slipstream.ID, Slipstream.class);
    if (stream != null) {
      stream.holdRun(player.uuid(), System.currentTimeMillis() + getConfig().runHoldMillis);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
  }

  private void launched(BrickbatHits.Launch launch) {
    if (getActiveLevel(launch.thrower()) > 0 && moving(launch.thrower())) {
      Fx.attach(this, launch.flying(), new FxCue(ArchitectDeclarations.Cues.SKIRMISH_TRAIL,
          FxArgs.builder().id("block", launch.block()).build()), FxKind.AESTHETIC, launch.thrower());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    boolean airborne = !RecentStep.grounded(player);
    double multiplier = multiplier(player, use.level(), e.entity() instanceof PlayerRef);
    if (multiplier > 1D) {
      e.setDamage(Math.max(e.damage(), Math.min(getConfig().damageCap, e.damage() * multiplier)));
    }
    if (airborne && refund(player)) {
      cue(player.location(), FxCue.of(ArchitectDeclarations.Cues.SKIRMISH_REFUND), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
              .dustBurst(SkillMaterial.AGILITY_AIR, getConfig().refundSparks, 0.2D, 0.6F)
              .sound(Id.minecraft("entity.wind_charge.wind_burst"), 0.25F, 1.6F));
    }
    return multiplier > 1D || airborne ? Outcome.QUIET : Outcome.MISSED;
  }

  /**
   * The damage multiplier for this throw: 1 at a plain sprint, rising with Slipstream's share of its top bonus (or the
   * run speed without Slipstream) to the level's top; full in the air after an Air Dash. Player targets stop lower.
   */
  double multiplier(PlayerRef player, int level, boolean playerTarget) {
    double top = byLevel(getConfig().topMultiplierByLevel, level);
    double result = 1D + ((top - 1D) * speedShare(player));
    return playerTarget ? Math.min(getConfig().playerMultiplierCap, result) : result;
  }

  private double speedShare(PlayerRef player) {
    if (!RecentStep.grounded(player) && dashed.containsKey(player.uuid())) {
      return 1D;
    }
    if (!moving(player)) {
      return 0D;
    }
    Slipstream stream = owned(Slipstream.ID, Slipstream.class);
    if (stream != null && Parents.level(stream, player) > 0) {
      return Slipstream.bonusShare(player);
    }
    Vec3 movement = player.movement().withY(0D);
    double span = getConfig().topSpeed - getConfig().sprintSpeed;
    double speed = Math.sqrt(movement.lengthSquared());
    return span <= 0D ? 0D : Math.max(0D, Math.min(1D, (speed - getConfig().sprintSpeed) / span));
  }

  private static boolean moving(PlayerRef player) {
    return player.isSprinting() || !RecentStep.grounded(player);
  }

  /** One Skyrunner charge back and Air Dash re-armed, at most the per-airtime cap; false once the cap is spent. */
  private boolean refund(PlayerRef player) {
    int used = refunds.getOrDefault(player.uuid(), 0);
    if (used >= getConfig().refundsPerAirtime) {
      return false;
    }
    refunds.put(player.uuid(), used + 1);
    Skyrunner skyrunner = owned(Skyrunner.ID, Skyrunner.class);
    if (skyrunner != null) {
      skyrunner.refundCharge(player);
    }
    AgilityAirDash dash = owned(AgilityAirDash.ID, AgilityAirDash.class);
    if (dash != null) {
      dash.refundCharge(player);
    }
    return true;
  }

  @ConfigDescription("Brickbat throws carry your speed, and a hit in mid-air gives back a mid-air charge and your Air Dash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage multiplier at full Slipstream speed or in the air after an Air Dash, at levels 1, 2 and 3.", impact = "Higher values make running throws hit harder.")
    double[] topMultiplierByLevel = {1.5D, 2.0D, 2.5D};
    @ConfigDoc(value = "Most damage one multiplied throw deals.", impact = "Lower values keep heavy blocks from one-shotting tough mobs.")
    double damageCap = 24D;
    @ConfigDoc(value = "Charge refunds per airtime from mid-air hits.", impact = "Higher values keep you in the air longer.")
    int refundsPerAirtime = 3;
    @ConfigDoc(value = "Highest multiplier against players, where Brickbat may hit players.", impact = "Lower values soften running throws in fights between players.")
    double playerMultiplierCap = 1.5D;
    @ConfigDoc(value = "Run speed in blocks per tick where the bonus starts without Slipstream.", impact = "Lower values give part of the bonus to a plain sprint.")
    double sprintSpeed = 0.28D;
    @ConfigDoc(value = "Run speed in blocks per tick that gives the full bonus without Slipstream.", impact = "Lower values reach the full bonus sooner.")
    double topSpeed = 0.42D;
    @ConfigDoc(value = "Share of the normal Brickbat wait at top speed.", impact = "Lower values let fast runners throw more often.")
    double waitShareAtTop = 0.5D;
    @ConfigDoc(value = "How long a throw keeps Slipstream's build-up through the swing, in milliseconds.", impact = "Higher values forgive slower re-sprints after a throw.")
    long runHoldMillis = 600L;
    @ConfigDoc(value = "White sparks at your feet on a refund, for players without the client mod.", impact = "Higher values show more sparks.")
    int refundSparks = 6;
  }
}
