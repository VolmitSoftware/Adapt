package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosDriftKernel;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Agility, first ability: a Pocket Watch pulse that slows your fall rearms a spent Air Dash charge,
 * and a dash taken while the slow holds travels farther.
 */
public final class BorrowedAirtime extends PairAbility<BorrowedAirtime.Config> {
  private static final Id CUE = Id.adapt("chronos/borrowed_airtime");

  private final Map<UUID, Integer> rearmed = new ConcurrentHashMap<>();
  private final Map<UUID, Charges> chargesBefore = new ConcurrentHashMap<>();

  private final Set<UUID> drifting = ConcurrentHashMap.newKeySet();
  private Subscription drift = Subscription.NONE;

  public BorrowedAirtime(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    AgilityAirDash.contributeSpeed(getId(), (PlayerRef player) -> drifting.contains(player.uuid())
        ? 1D + byLevel(getConfig().fartherByLevel, getActiveLevel(player)) : 1D);
  }

  @Override
  protected void onRuntimeActivated() {
    drift = MotionLedger.port().onAct(ChronosDriftKernel.ID, this::drifted);
  }

  @Override
  public void unregister() {
    drift.cancel();
    super.unregister();
  }

  /**
   * Where the client predicts the drift, Pocket Watch takes no potion: the first drifting tick of an airtime rearms a
   * spent dash and lengthens the predicted dash until landing.
   */
  private void drifted(PlayerRef player, MotionResult result) {
    if (result.cue() == null || !ChronosCues.SLOWFALL.equals(result.cue().id()) || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (drifting.add(player.uuid())) {
        AgilityAirDash dash = airDash();
        if (dash != null) {
          dash.regrant(player);
        }
      }
      if (rearmed.getOrDefault(player.uuid(), 0) < byLevel(getConfig().rearmsByLevel, getActiveLevel(player))) {
        fire(player, null, player.location(), false);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rearmsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().fartherByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !WatchKit.SLOW_FALLING.equals(e.modifiedType())
        || e.newEffect() == null || !WatchKit.pulse(player, e.newEffect()) || getActiveLevel(player) <= 0) {
      return;
    }
    AgilityAirDash dash = airDash();
    boolean spent = (dash != null && dash.chargesUsed.getOrDefault(player.uuid(), 0) > 0) || skyrunner(player) != null;
    if (spent && rearmed.getOrDefault(player.uuid(), 0) < byLevel(getConfig().rearmsByLevel, getActiveLevel(player))) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AgilityAirDash dash = airDash();
    PlayerRef player = use.player();
    if (dash != null && dash.rearmKernel(player)) {
      rearmed.merge(player.uuid(), 1, Integer::sum);
      cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter cueFx) ->
          ChronosCues.sandRig(this, player.location(), player, 0.3D, 0.9D));
      return Outcome.INSTANT;
    }
    Integer used = dash == null || dash.chargesUsed.getOrDefault(player.uuid(), 0) <= 0 ? null
        : dash.chargesUsed.computeIfPresent(player.uuid(), (UUID id, Integer spent) -> Math.max(0, spent - 1));
    Skyrunner skyrunner = skyrunner(player);
    if (used == null && (skyrunner == null || !skyrunner.refreshCharge(player))) {
      return Outcome.MISSED;
    }
    rearmed.merge(player.uuid(), 1, Integer::sum);
    showCharges(player, used == null ? null : dash, skyrunner);
    cue(player.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter cueFx) ->
        ChronosCues.sandRig(this, player.location(), player, 0.3D, 0.9D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() == InteractAction.LEFT_CLICK_AIR && getActiveLevel(player) > 0 && WatchKit.drifting(player)) {
      chargesBefore.put(player.uuid(), Charges.of(player));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    Charges before = chargesBefore.remove(player.uuid());
    if (before == null || !Charges.of(player).dashedSince(before)) {
      return;
    }
    Vec3 velocity = player.velocity();
    double farther = 1D + byLevel(getConfig().fartherByLevel, getActiveLevel(player));
    player.setVelocity(new Vec3(velocity.x() * farther, velocity.y(), velocity.z() * farther));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!rearmed.isEmpty() && e.player().isOnGround()) {
      rearmed.remove(e.player().uuid());
    }
    if (!drifting.isEmpty() && e.player().isOnGround() && drifting.remove(e.player().uuid())) {
      AgilityAirDash dash = airDash();
      if (dash != null) {
        dash.regrant(e.player());
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    rearmed.remove(e.player().uuid());
    chargesBefore.remove(e.player().uuid());
    drifting.remove(e.player().uuid());
  }

  /** The refilled dash charge as HUD pips: Air Dash's charges left, or Skyrunner's full mid-air charges. */
  private static void showCharges(PlayerRef player, @Nullable AgilityAirDash dash, @Nullable Skyrunner skyrunner) {
    int count;
    int max;
    if (dash != null) {
      max = dash.getMaxCharges(dash.getActiveLevel(player));
      count = Math.max(0, max - dash.chargesUsed.getOrDefault(player.uuid(), 0));
      HudStatus.charges(player.uuid(), dash, count, max);
    } else if (skyrunner != null) {
      max = skyrunner.getMidAirCharges(skyrunner.getActiveLevel(player));
      count = max;
    } else {
      return;
    }
    ChronosFidelity.hud(player, HudWidgets.PIPS, "dash", 40, FxArgs.builder()
        .integer(HudWidgets.COUNT, count)
        .integer(HudWidgets.MAX, max)
        .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
  }

  /** Skyrunner, which fuses Air Dash once Agility is mutated, when the player holds it. */
  private static @Nullable Skyrunner skyrunner(PlayerRef player) {
    Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    return skyrunner == null || !skyrunner.isEnabled() || skyrunner.getActiveLevel(player) <= 0 ? null : skyrunner;
  }

  private static @Nullable AgilityAirDash airDash() {
    AgilityAirDash dash = PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class);
    return dash == null || !dash.isEnabled() ? null : dash;
  }

  /** Air Dash's spent charges and Skyrunner's charges left, which a mutated Agility dashes with instead. */
  private record Charges(int airDashSpent, int skyrunnerLeft) {
    static Charges of(PlayerRef player) {
      AgilityAirDash dash = airDash();
      Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
      return new Charges(dash == null ? 0 : dash.chargesUsed.getOrDefault(player.uuid(), 0),
          skyrunner == null ? 0 : skyrunner.charges.getOrDefault(player.uuid(), 0));
    }

    boolean dashedSince(Charges before) {
      return airDashSpent > before.airDashSpent || skyrunnerLeft < before.skyrunnerLeft;
    }
  }

  @ConfigDescription("Pocket Watch's slow fall rearms Air Dash, and dashes during it go farther.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air Dash charges rearmed per airtime at levels 1, 2 and 3.", impact = "Higher values allow more dashes before landing.")
    int[] rearmsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Extra dash distance while the slow fall holds at levels 1, 2 and 3.", impact = "Higher values throw the dash farther.")
    double[] fartherByLevel = {0.25D, 0.4D, 0.6D};
  }
}
