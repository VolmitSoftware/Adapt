package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Blocking, second ability: a melee blow that lands on your shield while you draw is bashed back with
 * Bulwark Bash's shove, and your next shot at the attacker flies at full draw speed as a critical hit.
 */
public final class BashShot extends PairAbility<BashShot.Config> {
  private static final Set<DamageCause> MELEE = Set.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK);
  private static final double MILLIS_PER_TICK = 50D;
  private final Map<UUID, Mark> marks = playerState();
  /** Per player, the tick each bashed attacker can be bashed again. */
  private final Map<UUID, Map<UUID, Long>> bashed = playerState();

  public BashShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().shoveBlocksByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().critWindowMillis, 1), 2);
    statLore(v, Format.duration(getConfig().perAttackerMillis, 1), 3);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !MELEE.contains(e.cause())
        || !(e.damager() instanceof LivingRef attacker) || attacker.uuid().equals(player.uuid())
        || getActiveLevel(player) <= 0 || !ArrowShots.drawingLauncher(player)
        || !(PaviseArcher.covered(player, e) || BlockingShields.blocker(this, e) != null)) {
      return;
    }
    Map<UUID, Long> again = bashed.get(player.uuid());
    if (again != null && AdaptApi.clock().tick() < again.getOrDefault(attacker.uuid(), 0L)) {
      return;
    }
    fire(player, attacker, player.location(), false, new Bash(attacker));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    Mark mark = player == null ? null : marks.get(player.uuid());
    if (mark == null || AdaptApi.clock().tick() > mark.until() || getActiveLevel(player) <= 0
        || !mark.attacker().isValid() || mark.attacker().isDead()
        || !aimedAt(player, mark.attacker(), ArrowShots.arrow(e))) {
      return;
    }
    fire(player, mark.attacker(), player.location(), false, new Shot(ArrowShots.arrow(e)));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Bash bash = context(Bash.class);
    if (bash != null) {
      return bash(player, bash.attacker(), use.level());
    }
    Shot shot = context(Shot.class);
    return shot == null ? Outcome.MISSED : crit(player, shot, use.level());
  }

  private Outcome bash(PlayerRef player, LivingRef attacker, int level) {
    if (!canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    BlockingBulwarkBash.shove(this, player, attacker, byLevel(getConfig().shoveBlocksByLevel, level), getConfig().slowTicks);
    marks.put(player.uuid(), new Mark(attacker, now + ticks(getConfig().critWindowMillis)));
    Map<UUID, Long> again = bashed.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    again.values().removeIf((Long tick) -> tick <= now);
    again.put(attacker.uuid(), now + ticks(getConfig().perAttackerMillis));
    addStat(player, "ranged.bash-shot.attackers-bashed", 1);
    Loc feet = attacker.location();
    cue(feet, new FxCue(RangedPairCues.BASH_SHOT, FxArgs.builder()
            .vector("direction", player.location().direction().withY(0D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CLOUD, 8, 0.4D));
    return Outcome.QUIET;
  }

  private Outcome crit(PlayerRef player, Shot shot, int level) {
    marks.remove(player.uuid());
    ArrowShots.raiseToFullDraw(shot.arrow(), getConfig().fullDrawSpeed, true);
    addStat(player, "ranged.bash-shot.crit-shots", 1);
    cue(FxAnchors.hand(player, Hand.MAIN_HAND), new FxCue(RangedPairCues.BASH_CRIT,
            FxArgs.builder().vector("direction", player.eyeLocation().direction()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 8, 0.4D));
    return Outcome.QUIET;
  }

  /** Whether the shot leaves within the aim cone of the target, judged level so a shot at its head or feet counts. */
  private boolean aimedAt(PlayerRef player, LivingRef target, ProjectileRef arrow) {
    Vec3 toward = target.location().position().subtract(player.location().position()).withY(0D);
    Vec3 flight = arrow.velocity().withY(0D);
    return toward.lengthSquared() > 1.0E-6D && flight.lengthSquared() > 1.0E-6D
        && flight.normalize().dot(toward.normalize()) >= Math.cos(Math.toRadians(getConfig().aimConeDegrees));
  }

  private static long ticks(long millis) {
    return Math.round(millis / MILLIS_PER_TICK);
  }

  /** A melee blow the shield took and who threw it. */
  private record Bash(LivingRef attacker) {
  }

  /** A bow shot about to leave toward the attacker that was bashed. */
  private record Shot(ProjectileRef arrow) {
  }

  /** The bashed attacker and the tick the crit window on it closes. */
  private record Mark(LivingRef attacker, long until) {
  }

  @ConfigDescription("A melee hit that lands on your shield while you draw bashes the attacker back, and your next shot at it flies at full draw speed as a critical hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks the attacker is bashed back at levels 1, 2 and 3.", impact = "Higher values throw the attacker farther back.")
    double[] shoveBlocksByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Ticks the bashed attacker is slowed.", impact = "Higher values keep the attacker slow for longer.")
    int slowTicks = 30;
    @ConfigDoc(value = "Milliseconds after a bash in which your next shot at the attacker flies at full draw as a critical hit.", impact = "Higher values give more time to answer.")
    long critWindowMillis = 3_000L;
    @ConfigDoc(value = "Milliseconds before the same attacker can be bashed again.", impact = "Higher values stop an attacker being bounced back as often.")
    long perAttackerMillis = 4_000L;
    @ConfigDoc(value = "Widest sideways angle between your shot and the attacker, in degrees, for a shot to count as aimed at it.", impact = "Higher values forgive a looser aim.")
    double aimConeDegrees = 25D;
    @ConfigDoc(value = "Speed of a fully drawn arrow, in blocks per tick.", impact = "Higher values make the answering shot fly faster and hit harder.")
    double fullDrawSpeed = 3D;
  }
}
