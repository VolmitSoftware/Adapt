package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Trag'Oul, second ability: an arrow loosed toward creatures Death Sense would show as badly wounded
 * seeks the most wounded of them, as Heartseeker does, from farther away than a sound one.
 */
public final class WoundSeeker extends PairAbility<WoundSeeker.Config> {
  private final SeekingArrows seekers = new SeekingArrows();

  public WoundSeeker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraRangeByLevel, level), 0), 1);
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
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double range = getConfig().baseRange + byLevel(getConfig().extraRangeByLevel, use.level());
    Loc eye = player.eyeLocation();
    Vec3 aim = ArrowShots.arrow(shot).velocity().normalize();
    LivingRef best = null;
    double bestShare = 1D;
    for (EntityRef entity : player.nearbyEntities(range, range, range)) {
      if (!(entity instanceof LivingRef living) || living.isDead() || living.uuid().equals(player.uuid())
          || living.maxHealth() <= 0D) {
        continue;
      }
      double share = living.health() / living.maxHealth();
      Vec3 to = living.location().add(0D, living.height() * 0.5D, 0D).position().subtract(eye.position());
      if (share >= getConfig().woundedShare || to.lengthSquared() > range * range || to.lengthSquared() < 1.0E-4D
          || to.normalize().dot(aim) < getConfig().aimCone || !canDamageTarget(player, living)) {
        continue;
      }
      if (share < bestShare) {
        bestShare = share;
        best = living;
      }
    }
    if (best == null) {
      return Outcome.MISSED;
    }
    seekers.track(ArrowShots.arrow(shot), best, Math.toRadians(getConfig().turnDegreesPerTick), getConfig().seekTicks, range, this);
    if (!RangedFidelity.outline(player, "wound", best, new Rgb(120, 30, 40), getConfig().seekTicks)) {
      fx(best, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player).burst(Particles.DAMAGE_INDICATOR, 3, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows seek badly wounded creatures you aim near, from farther away than sound ones.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks of seeking range wounded creatures add at levels 1, 2 and 3.", impact = "Higher values lock on from farther.")
    double[] extraRangeByLevel = {8D, 14D, 20D};
    @ConfigDoc(value = "Seeking range before the wounded bonus, in blocks.", impact = "Higher values lock on from farther.")
    double baseRange = 16D;
    @ConfigDoc(value = "Health share below which a creature counts as badly wounded.", impact = "Higher values count lightly hurt creatures too.")
    double woundedShare = 0.5D;
    @ConfigDoc(value = "How close to the aim a creature must be, as the cosine of the angle.", impact = "Lower values accept creatures farther off the aim.")
    double aimCone = 0.9D;
    @ConfigDoc(value = "Largest turn of the arrow per tick, in degrees.", impact = "Higher values make tighter turns.")
    double turnDegreesPerTick = 10D;
    @ConfigDoc(value = "Ticks the arrow keeps seeking after it leaves the bow.", impact = "Higher values seek for longer flights.")
    int seekTicks = 60;
  }
}
