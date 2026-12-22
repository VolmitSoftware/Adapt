package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Agility, first ability: every Air Dash, Skyrunner dash or slide calls Storm Strike's bolt down on
 * the creatures it passes, wet or dry. The move is followed for a few ticks; each tick scans a small radius around the
 * player, and each creature found is struck once per move and once per gap, up to the level's cap.
 */
public final class StormDash extends PairAbility<StormDash.Config> {
  private static final int STRIKE_TICKS = 8;

  /** Owner, then struck creature, then when this ability last struck it. */
  private final Map<UUID, Map<UUID, Long>> struckAt = playerState();
  private Subscription airDash = Subscription.NONE;
  private Subscription skyDash = Subscription.NONE;
  private Subscription slide = Subscription.NONE;
  private Subscription slipstream = Subscription.NONE;

  public StormDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lightning_rod"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    airDash = AgilityAirDash.onDash((PlayerRef player, Vec3 direction) -> moved(player, direction, getConfig().dashTicks));
    skyDash = Skyrunner.onDash((PlayerRef player) -> moved(player, Vec3.ZERO, getConfig().dashTicks));
    slide = AgilitySlipstreamSlide.onSlide((PlayerRef player) -> moved(player, Vec3.ZERO, getConfig().slideTicks));
    slipstream = Slipstream.onSlide((PlayerRef player) -> moved(player, Vec3.ZERO, getConfig().slideTicks));
  }

  @Override
  public void unregister() {
    airDash.cancel();
    skyDash.cancel();
    slide.cancel();
    slipstream.cancel();
    struckAt.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().targetsByLevel, level), 2);
    statLore(v, Format.duration(getConfig().targetGapMillis, 0), 3);
  }

  /** A move started: follow it and strike what it passes. */
  private void moved(PlayerRef player, Vec3 direction, int ticks) {
    int level = getActiveLevel(player);
    if (level <= 0 || SeaborneKit.stormLevel(player) <= 0) {
      return;
    }
    Move move = new Move(heading(player, direction), byLevel(getConfig().targetsByLevel, level));
    trail(player, ticks);
    SeaborneKit.followJet(player, ticks, (int tick) -> {
      for (LivingRef creature : SeaborneKit.around(player, player.location(), getConfig().reach)) {
        if (move.struck >= move.cap) {
          return false;
        }
        if (!move.passed.add(creature.uuid()) || !due(player, creature, System.currentTimeMillis())) {
          continue;
        }
        if (fire(player, creature, creature.location(), Mutations.farmed(player, creature), new Hit(creature, move))) {
          move.struck++;
        }
      }
      return move.struck < move.cap;
    });
  }

  private static Vec3 heading(PlayerRef player, Vec3 direction) {
    Vec3 flat = direction.withY(0D);
    if (flat.lengthSquared() > 1.0E-6D) {
      return flat.normalize();
    }
    Vec3 moving = player.velocity().withY(0D);
    return moving.lengthSquared() > 1.0E-4D ? moving.normalize()
        : Vec3.fromRotation(player.location().yaw(), 0F).withY(0D).normalize();
  }

  /** Whether this ability's gap for {@code creature} has passed: 2 s for creatures, longer for players. */
  private boolean due(PlayerRef player, LivingRef creature, long now) {
    Long last = struckAt.getOrDefault(player.uuid(), Map.of()).get(creature.uuid());
    long gap = creature instanceof PlayerRef ? getConfig().playerGapMillis : getConfig().targetGapMillis;
    return last == null || now - last >= gap;
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = hit.target();
    double share = byLevel(getConfig().shareByLevel, use.level());
    if (!strike(player, target, share)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Map<UUID, Long> struck = struckAt.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    struck.values().removeIf((Long at) -> now - at >= Math.max(getConfig().targetGapMillis, getConfig().playerGapMillis));
    struck.put(target.uuid(), now);
    if (hit.move().struck == 0) {
      knockAside(player, target, hit.move().heading());
    }
    strikeCue(player, target);
    return Outcome.QUIET;
  }

  /** Storm Strike's bolt: the guarded pair bolt on creatures, Storm Strike's own player rules on players. */
  private boolean strike(PlayerRef player, LivingRef target, double share) {
    if (target instanceof PlayerRef) {
      SeaborneStormStrike storm = SeaborneKit.storm();
      return storm != null && storm.strike(player, target, share * getConfig().playerShare, SeaborneStormStrike.Flags.NONE);
    }
    return SeaborneKit.bolt(player, target, SeaborneKit.stormDamage(player) * share);
  }

  /** Pushes the creature off the dash line, to the side it already stands on. */
  private void knockAside(PlayerRef player, LivingRef target, Vec3 heading) {
    if (isProtectedFriendly(player, target) || !canDamageTarget(player, target)) {
      return;
    }
    Vec3 side = heading.cross(Vec3.UP);
    Vec3 offset = target.location().position().subtract(player.location().position());
    if (side.dot(offset) < 0D) {
      side = side.multiply(-1D);
    }
    target.setVelocity(target.velocity().add(side.normalize().multiply(getConfig().knockAside)).withY(getConfig().knockLift));
  }

  /** The streak that follows the move, from the dash's start. */
  private void trail(PlayerRef player, int ticks) {
    cue(player, new FxCue(SeaborneDeclarations.Cues.STORM_DASH_TRAIL, FxArgs.builder()
            .integer("ticks", ticks).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.5F, 1.4F);
          timeline(player, FxKind.AESTHETIC, player).duration(ticks).priority(FxPriority.GAMEPLAY).cullRadius(32D)
              .frame((FxEmitter streak, int tick, double progress) -> streak
                  .particle(Particles.ELECTRIC_SPARK, 1, 0D, 0.9D, 0D, 0.15D, 0D)
                  .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.8F), 1, 0D, 0.6D, 0D, 0.1D, 0D))
              .start();
        });
  }

  /** The bolt's crackle from the dasher to the creature and the air kicked up at its feet. */
  private void strikeCue(PlayerRef player, LivingRef target) {
    Loc at = target.location();
    Vec3 from = player.location().position().add(0D, player.height() * 0.5D, 0D);
    cue(at, new FxCue(SeaborneDeclarations.Cues.STORM_DASH, FxArgs.builder()
            .vector("from", from).number("height", target.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          fallback.burst(Particles.ELECTRIC_SPARK, 8, 0.4D)
              .particle(Particles.CLOUD, 3, 0D, 0.1D, 0D, 0.4D, 0.02D)
              .particle(Particles.dust(SkillMaterial.AGILITY_AIR, 1F), 4, 0D, 0.1D, 0D, 0.5D, 0D);
          PackScene ring = PackScene.open(this, at.add(0D, 0.05D, 0D), 48D, STRIKE_TICKS + 4, FxKind.AESTHETIC, player, 0.3D);
          if (ring != null) {
            ring.part(PackLook.SHOCK_RING, SkillMaterial.SEABORNE_WATER, Vec3.ZERO, new Vec3(1.6D, 0.05D, 1.6D), Quat.IDENTITY, 0D);
            ring.part(PackLook.GUST_RING, SkillMaterial.AGILITY_AIR, new Vec3(0D, 0.1D, 0D), new Vec3(1.2D, 0.05D, 1.2D), Quat.IDENTITY, 0D);
            ring.start(3, STRIKE_TICKS);
            ring.later(STRIKE_TICKS - 3, () -> ring.end(5, 1.4D));
          }
        });
  }

  private static final class Move {
    private final Vec3 heading;
    private final int cap;
    private final Set<UUID> passed = new HashSet<>();
    private int struck;

    private Move(Vec3 heading, int cap) {
      this.heading = heading;
      this.cap = cap;
    }

    private Vec3 heading() {
      return heading;
    }
  }

  private record Hit(LivingRef target, Move move) {
  }

  @ConfigDescription("Air Dashes and slides call Storm Strike's lightning on the creatures they pass, wet or dry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Storm Strike's damage each bolt deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] shareByLevel = {0.75D, 1D, 1.25D};
    @ConfigDoc(value = "Most creatures one dash or slide strikes at levels 1, 2 and 3.", impact = "Higher values strike more of a crowd.")
    int[] targetsByLevel = {2, 3, 4};
    @ConfigDoc(value = "How close the move must pass a creature, in blocks.", impact = "Higher values strike creatures farther off the line.")
    double reach = 1.5D;
    @ConfigDoc(value = "Shortest time between two bolts of this ability on one creature, in milliseconds.", impact = "Lower values let quick moves strike the same creature again.")
    long targetGapMillis = 2_000L;
    @ConfigDoc(value = "Share of the bolt a player takes, where Storm Strike may strike players.", impact = "Higher values hurt players more.")
    double playerShare = 0.75D;
    @ConfigDoc(value = "Shortest time between two bolts of this ability on one player, in milliseconds.", impact = "Lower values strike players more often.")
    long playerGapMillis = 4_000L;
    @ConfigDoc(value = "Ticks of a dash's path that are watched.", impact = "Higher values catch creatures at the end of longer dashes.")
    int dashTicks = 8;
    @ConfigDoc(value = "Ticks of a slide's path that are watched.", impact = "Higher values catch creatures at the end of longer slides.")
    int slideTicks = 12;
    @ConfigDoc(value = "Sideways push on the first creature struck each move, in blocks per tick; about 1.5 blocks.", impact = "Higher values clear the path farther.")
    double knockAside = 0.6D;
    @ConfigDoc(value = "Upward push with the sideways one, in blocks per tick.", impact = "Higher values lift the creature as it is pushed.")
    double knockLift = 0.2D;
  }
}
