package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Golemancy, first ability: your arrows seek the mob your nearest golem is fighting, as Heartseeker
 * does, with no lock needed, and they never hit your golems.
 */
public final class SpotterShot extends PairAbility<SpotterShot.Config> {
  private final SeekingArrows seekers = new SeekingArrows();

  public SpotterShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemRangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().turnShareByLevel, level), 0), 2);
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

  @Handle(priority = EventPriority.LOW)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = e.hitEntity() == null ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player != null && getActiveLevel(player) > 0 && OwnedGolems.ownedBy(e.hitEntity(), player.uuid())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    for (MobRef golem : OwnedGolems.near(player, byLevel(getConfig().golemRangeByLevel, use.level()))) {
      LivingRef foe = golem.target();
      if (foe != null && foe.isValid() && !foe.isDead() && !foe.uuid().equals(player.uuid()) && canDamageTarget(player, foe)) {
        double turn = Math.toRadians(getConfig().heartseekerTurnDegrees * byLevel(getConfig().turnShareByLevel, use.level()));
        seekers.track(ArrowShots.arrow(shot), foe, turn, getConfig().seekTicks, getConfig().seekRange, this);
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Arrows seek the mob your nearest golem is fighting and pass through your golems.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks from you within which a fighting golem guides your arrows, at levels 1, 2 and 3.", impact = "Higher values follow golems farther away.")
    double[] golemRangeByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Share of Heartseeker's turn the arrows get at levels 1, 2 and 3.", impact = "Higher values bend arrows harder toward the mob.")
    double[] turnShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Heartseeker's turn per tick, in degrees, that the share applies to.", impact = "Higher values make tighter turns at every level.")
    double heartseekerTurnDegrees = 12D;
    @ConfigDoc(value = "Blocks within which an arrow keeps seeking the mob.", impact = "Higher values seek farther targets.")
    double seekRange = 48D;
    @ConfigDoc(value = "Ticks an arrow keeps seeking after it leaves the bow.", impact = "Higher values seek for longer flights.")
    int seekTicks = 60;
  }
}
