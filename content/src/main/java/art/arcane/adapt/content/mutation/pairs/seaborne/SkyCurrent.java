package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneJet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Seaborne leading Agility, third ability: a mid-air sneak shortly after an Agility move jets the player along their
 * look, spending a Maelstrom or Hydro Jet charge, a few times per airtime. A water jet that breaks the surface throws
 * the player up into the same chain with one extra air jet. Wall Jump and Skyrunner keep every sneak they can use.
 */
public final class SkyCurrent extends PairAbility<SkyCurrent.Config> {
  static final Id JETS = Id.adapt("seaborne/sky_current");
  static final Id BREACHED = Id.adapt("seaborne/sky_current_breach");
  private static final AgilityMoves.MoveKind[] MOVES = {AgilityMoves.MoveKind.DASH, AgilityMoves.MoveKind.WALL_JUMP,
      AgilityMoves.MoveKind.SUPER_JUMP, AgilityMoves.MoveKind.VAULT, AgilityMoves.MoveKind.AIR_JUMP};
  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;

  private final Map<UUID, Long> leapAt = playerState();

  public SkyCurrent(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().airJetsByLevel, level), 1);
    statLore(v, Format.pc(getConfig().forceShare, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().liftByLevel, level), 0), 3);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 4);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerJumpEvent e) {
    if (e.player().isSprinting()) {
      leapAt.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  /** Runs before Skyrunner and Wall Jump read the sneak, so their charges and latches are seen as they were. */
  @Handle(priority = EventPriority.LOW, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || player.isOnGround() || player.isInWater() || player.isSwimming() || player.isGliding()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || nearWall(player) || skyrunnerCharges(player) > 0 || !opened(player)) {
      return;
    }
    int most = byLevel(getConfig().airJetsByLevel, level) + AgilityMoves.Airtime.count(player, BREACHED);
    if (AgilityMoves.Airtime.count(player, JETS) >= most
        || !SeaborneJet.respectsFoodReserve(player.foodLevel(), player.saturation(), player.exhaustion(), getConfig().hungerCost, 0)
        || !SeaborneKit.spendJet(player, 1)) {
      return;
    }
    AgilityMoves.Airtime.take(player, JETS, most);
    fire(player, null, player.location(), false, new AirJet(most));
  }

  /** Whether an Agility move, a sprint-jump or a breach opened the air jet window. */
  private boolean opened(PlayerRef player) {
    Long leap = leapAt.get(player.uuid());
    return AgilityMoves.movedWithin(player, getConfig().windowMillis, MOVES)
        || (leap != null && System.currentTimeMillis() - leap <= getConfig().windowMillis);
  }

  /** A solid face in latch range: the sneak belongs to Wall Jump or Skyrunner's latch. */
  private static boolean nearWall(PlayerRef player) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (sky != null && sky.latch.findWall(player) != null) {
      return true;
    }
    AgilityWallJump wallJump = PairAbility.owned(AgilityWallJump.ID, AgilityWallJump.class);
    return wallJump != null && wallJump.latchable(player);
  }

  /** Skyrunner's mid-air charges left this airtime; they go first. */
  private static int skyrunnerCharges(PlayerRef player) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    return sky == null || sky.getActiveLevel(player) <= 0 ? 0 : sky.charges.getOrDefault(player.uuid(), 0);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void jetted(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  /** A water jet: watch for it breaking the surface. */
  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    SeaborneKit.followJet(player, getConfig().breachTicks, (int tick) -> {
      if (player.isInWater() || player.isSwimming()) {
        return true;
      }
      if (player.velocity().y() > 0D) {
        fire(player, null, player.location(), false, new Breach(heading));
      }
      return false;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    AirJet air = context(AirJet.class);
    if (air != null) {
      return airJet(player, air.most());
    }
    Breach breach = context(Breach.class);
    if (breach == null || !AgilityMoves.Airtime.take(player, BREACHED, 1)) {
      return Outcome.MISSED;
    }
    leapAt.put(player.uuid(), System.currentTimeMillis());
    Vec3 flat = breach.heading().withY(0D);
    Vec3 along = flat.lengthSquared() > 1.0E-6D ? flat.normalize().multiply(player.velocity().withY(0D).length()) : Vec3.ZERO;
    player.setVelocity(along.withY(launchSpeed(byLevel(getConfig().liftByLevel, use.level()))));
    burst(player, player.velocity(), true);
    return Outcome.QUIET;
  }

  private Outcome airJet(PlayerRef player, int most) {
    int used = AgilityMoves.Airtime.count(player, JETS);
    if (used <= 1) {
      player.setFallDistance(0F);
    }
    Vec3 direction = SeaborneJet.launch(player, getConfig().jetForce * getConfig().forceShare, getConfig().hungerCost);
    HudStatus.charges(player.uuid(), this, Math.max(0, most - used), most);
    burst(player, direction, false);
    return Outcome.QUIET;
  }

  /** The vertical speed that carries a falling body {@code blocks} up before it stops, under vanilla gravity and drag. */
  static double launchSpeed(double blocks) {
    double low = 0D;
    double high = 4D;
    for (int step = 0; step < 32; step++) {
      double mid = (low + high) / 2D;
      if (peak(mid) < blocks) {
        low = mid;
      } else {
        high = mid;
      }
    }
    return high;
  }

  private static double peak(double speed) {
    double height = 0D;
    double v = speed;
    while (v > 0D) {
      height += v;
      v = (v - GRAVITY) * DRAG;
    }
    return height;
  }

  /** A ring of spray at the burst and a short water trail behind it. */
  private void burst(PlayerRef player, Vec3 direction, boolean breach) {
    cue(player, new FxCue(SeaborneDeclarations.Cues.SKY_CURRENT, FxArgs.builder()
            .vector("direction", direction).flag("breach", breach).integer("ticks", getConfig().trailTicks).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          fallback.ring(Particles.SPLASH, 0.6D, 10, 0.9D)
              .particle(Particles.BUBBLE_POP, 4, 0D, 0.9D, 0D, 0.3D, 0.02D)
              .sound(breach ? Sounds.ENTITY_DOLPHIN_SPLASH : Sounds.ENTITY_PLAYER_SPLASH, 0.6F, breach ? 1.1F : 1.4F);
          timeline(player, FxKind.AESTHETIC, player).duration(getConfig().trailTicks).priority(FxPriority.TRAIL)
              .cullRadius(32D).frame((FxEmitter wake, int tick, double progress) -> wake
                  .particle(Particles.dust(SkillMaterial.SEABORNE_FOAM, 0.8F), 1, 0D, 0.5D, 0D, 0.1D, 0D)
                  .particle(Particles.SPLASH, 1, 0D, 0.5D, 0D, 0.1D, 0D))
              .start();
        });
  }

  private record AirJet(int most) {
  }

  private record Breach(Vec3 heading) {
  }

  @ConfigDescription("Sneak in mid-air after an Agility move to jet along your look on a Maelstrom or Hydro Jet charge; a jet out of the water throws you up into the chain.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air jets per airtime at levels 1, 2 and 3; landing or entering water refills them.", impact = "Higher values chain more jets.")
    int[] airJetsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of the water jet's force an air jet pushes with.", impact = "Higher values push farther.")
    double forceShare = 0.7D;
    @ConfigDoc(value = "Water jet force the share is taken from, Maelstrom's at level 1.", impact = "Higher values push farther.")
    double jetForce = 1.3D;
    @ConfigDoc(value = "How long after an Agility move or a sprint-jump an air jet can start, in milliseconds.", impact = "Higher values give more time to chain.")
    long windowMillis = 2_000L;
    @ConfigDoc(value = "Height in blocks a water jet that breaks the surface throws you, at levels 1, 2 and 3.", impact = "Higher values throw you higher.")
    double[] liftByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks after a water jet within which leaving the water counts as a breach.", impact = "Higher values let longer jets breach.")
    int breachTicks = 20;
    @ConfigDoc(value = "Hunger exhaustion each air jet costs.", impact = "Higher values make air jets more tiring.")
    double hungerCost = 1.5D;
    @ConfigDoc(value = "Ticks the water trail follows an air jet.", impact = "Higher values draw a longer trail.")
    int trailTicks = 6;
  }
}
