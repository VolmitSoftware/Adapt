package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Seaborne leading Agility, first ability: a Hydro Jet that bursts out through the surface keeps flying, with Air Dash
 * charges to spend and a landing that rolls on its own.
 */
public final class SurfaceBreach extends PairAbility<SurfaceBreach.Config> {
  private static final Id OWNER = Id.adapt("seaborne/surface_breach");
  private final Map<UUID, Breach> breaches = playerState();

  public SurfaceBreach(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
    MotionGrant.of(AgilityMotionIds.KERNEL_AIR_DASH).onAct(OWNER, this::dashed);
  }

  private void dashed(PlayerRef player, MotionResult result) {
    Breach breach = breaches.get(player.uuid());
    if (breach == null || !breach.predicted) {
      return;
    }
    breach.dashes -= Math.max(1, result.chargeSpend());
    if (breach.dashes <= 0) {
      MotionGrant.of(AgilityMotionIds.KERNEL_AIR_DASH).sync(player, OWNER, new MotionTuning(0, Map.of()));
    }
  }

  private boolean handOff(PlayerRef player, Breach breach, int level) {
    if (!MotionGrant.live()) {
      return false;
    }
    MotionGrant dash = MotionGrant.of(AgilityMotionIds.KERNEL_AIR_DASH);
    dash.sync(player, OWNER, new MotionTuning(level, Map.of("speed", getConfig().dashSpeed,
        "lift", Math.max(0.2D, getConfig().lift * 0.5D))));
    if (!dash.granted(player.uuid())) {
      return false;
    }
    dash.charge(player, breach.dashes, 0);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (breaches.get(player.uuid()) != breach || System.currentTimeMillis() >= breach.until) {
        dash.sync(player, OWNER, new MotionTuning(0, Map.of()));
      }
    }, Math.max(1L, getConfig().windowMillis / 50L) + 1L);
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().dashesByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().rollFallByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    SeaborneKit.followJet(player, getConfig().watchTicks, (int tick) -> {
      if (player.isInWater() || player.isSwimming()) {
        return true;
      }
      if (player.velocity().y() > 0D) {
        fire(player, null, player.location(), false);
      }
      return false;
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    Breach breach = breaches.get(player.uuid());
    if (e.action() != InteractAction.LEFT_CLICK_AIR || breach == null || breach.predicted || player.isOnGround()) {
      return;
    }
    if (System.currentTimeMillis() > breach.until || breach.dashes <= 0) {
      return;
    }
    breach.dashes--;
    Vec3 view = player.eyeLocation().direction().normalize();
    player.setVelocity(view.multiply(getConfig().dashSpeed).withY(Math.max(0.2D, view.y() * getConfig().dashSpeed)));
    Loc chest = player.location().add(0D, 1.0D, 0D);
    Looks.tether(this, chest, chest.add(view.multiply(-1.4D)), 8, new Rgb(235, 240, 245), FxKind.AESTHETIC, player);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.CLOUD, 2, 0D, 0.5D, 0D, 0.2D, 0D)
        .sound(
Sounds.ENTITY_PHANTOM_FLAP, 0.6F, 1.4F);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Breach breach = breaches.remove(player.uuid());
    if (breach != null && System.currentTimeMillis() <= breach.until && player.fallDistance() <= breach.rollFall) {
      e.setCancelled(true);
      if (breach.predicted) {
        cue(player.location(), new FxCue(SeaborneDeclarations.Cues.BREACH_LANDING, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.SPLASH, 10, 0D, 0.1D, 0D, 0.5D, 0.05D)
            .particle(Particles.CLOUD, 4, 0D, 0.1D, 0D, 0.3D, 0.01D)
            .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.4F, 1.4F));
        return;
      }
      fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .particle(Particles.CLOUD, 8, 0D, 0.1D, 0D, 0.4D, 0.02D);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Breach breach = new Breach(byLevel(getConfig().dashesByLevel, level),
        byLevel(getConfig().rollFallByLevel, level), System.currentTimeMillis() + getConfig().windowMillis);
    breaches.put(player.uuid(), breach);
    breach.predicted = handOff(player, breach, level);
    player.setVelocity(player.velocity().add(0D, getConfig().lift, 0D));
    cue(player.location(), new FxCue(SeaborneDeclarations.Cues.SURFACE_LAUNCH, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 20, 0D, 0D, 0D, 0.6D, 0.1D)
        .sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  private static final class Breach {
    private int dashes;
    private boolean predicted;
    private final double rollFall;
    private final long until;

    private Breach(int dashes, double rollFall, long until) {
      this.dashes = dashes;
      this.rollFall = rollFall;
      this.until = until;
    }
  }

  @ConfigDescription("A Hydro Jet out through the surface keeps flying, with Air Dash charges and a landing that rolls itself.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air Dash charges a breach gives at levels 1, 2 and 3; left click in the air to dash.", impact = "Higher values allow more dashes after a breach.")
    int[] dashesByLevel = {1, 1, 2};
    @ConfigDoc(value = "Longest fall in blocks the landing rolls off at levels 1, 2 and 3.", impact = "Higher values save you from higher falls.")
    double[] rollFallByLevel = {10D, 15D, 20D};
    @ConfigDoc(value = "How long after the breach the dashes and the roll stay ready, in milliseconds.", impact = "Higher values keep them ready longer.")
    long windowMillis = 6_000L;
    @ConfigDoc(value = "Upward push added as you leave the water.", impact = "Higher values throw you higher.")
    double lift = 0.4D;
    @ConfigDoc(value = "Speed of each Air Dash in blocks per tick.", impact = "Higher values dash farther.")
    double dashSpeed = 1.1D;
    @ConfigDoc(value = "Ticks after the jet within which leaving the water counts as a breach.", impact = "Higher values let longer jets breach.")
    int watchTicks = 20;
  }
}
