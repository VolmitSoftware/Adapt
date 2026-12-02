package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Hunter, first ability: an arrow hit that leaves a mob badly wounded marks it with a blood trail, as
 * Stalker's Trail does for a melee wound, and an arrow loosed toward the marked mob seeks it from past Trueflight's
 * range.
 */
public final class BloodFletching extends PairAbility<BloodFletching.Config> {
  private static final Rgb BLOOD = new Rgb(150, 20, 20);
  private final Map<UUID, Trail> trails = playerState();
  private final SeekingArrows seekers = new SeekingArrows();

  public BloodFletching(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().woundedShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().extraRangeByLevel, level), 0), 2);
  }

  @Override
  public boolean hasTickDemand() {
    return !seekers.isEmpty();
  }

  @Override
  public void onTick() {
    seekers.steer();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      int level = getActiveLevel(player);
      if (level > 0 && target.isValid() && !target.isDead() && target.maxHealth() > 0D
          && target.health() / target.maxHealth() <= byLevel(getConfig().woundedShareByLevel, level)) {
        trails.put(player.uuid(), new Trail(target, AdaptApi.clock().tick() + getConfig().trailTicks));
        cue(target.location(), FxCue.of(HunterFidelity.CUE_BLOOD_DECAL), FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter emitter) -> emitter.only(player).dustBurst(BLOOD, 8, 0.3D, 1.2F));
      }
    }, 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !trails.containsKey(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, trails.get(player.uuid()).prey(), player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    trails.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    Trail trail = trails.get(player.uuid());
    if (shot == null || trail == null) {
      return Outcome.MISSED;
    }
    LivingRef prey = trail.prey();
    if (AdaptApi.clock().tick() > trail.untilTick() || !prey.isValid() || prey.isDead()) {
      trails.remove(player.uuid());
      return Outcome.MISSED;
    }
    double range = getConfig().trueflightRange + byLevel(getConfig().extraRangeByLevel, use.level());
    Loc eye = player.eyeLocation();
    Vec3 to = prey.location().add(0D, prey.height() * 0.5D, 0D).position().subtract(eye.position());
    Vec3 aim = ArrowShots.arrow(shot).velocity();
    if (!prey.world().uid().equals(player.world().uid()) || to.lengthSquared() > range * range || aim.lengthSquared() < 1.0E-6D
        || to.lengthSquared() < 1.0E-4D || to.normalize().dot(aim.normalize()) < getConfig().aimCone) {
      return Outcome.MISSED;
    }
    seekers.track(ArrowShots.arrow(shot), prey, Math.toRadians(getConfig().turnDegreesPerTick), getConfig().seekTicks, range,
        this, AdaptParticles.BLOOD_DROP);
    return Outcome.INSTANT;
  }

  private record Trail(LivingRef prey, long untilTick) {
  }

  @ConfigDescription("An arrow wound marks a blood trail, and arrows loosed toward the wounded mob seek it from far away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Health share at or under which a hit mob leaves a trail, at levels 1, 2 and 3.", impact = "Higher values mark mobs that are less hurt.")
    double[] woundedShareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Blocks of lock range past Trueflight's at levels 1, 2 and 3.", impact = "Higher values seek from farther.")
    double[] extraRangeByLevel = {8D, 16D, 24D};
    @ConfigDoc(value = "Trueflight's lock range the bonus adds to, in blocks.", impact = "Higher values seek from farther at every level.")
    double trueflightRange = 24D;
    @ConfigDoc(value = "Ticks a blood trail lasts.", impact = "Higher values keep the prey marked longer.")
    int trailTicks = 400;
    @ConfigDoc(value = "How close to the aim the prey must be, as the cosine of the angle.", impact = "Lower values accept prey farther off the aim.")
    double aimCone = 0.85D;
    @ConfigDoc(value = "Largest turn of the arrow per tick, in degrees.", impact = "Higher values make tighter turns.")
    double turnDegreesPerTick = 10D;
    @ConfigDoc(value = "Ticks the arrow keeps seeking after it leaves the bow.", impact = "Higher values seek for longer flights.")
    int seekTicks = 80;
  }
}
