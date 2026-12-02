package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.function.Predicate;

/** Fish Whisperer's schooling: a fish swims after its whisperer while they stay in range and keep the ability. */
final class SeaborneSchoolGoal implements AdaptGoal {
  static final Id KEY = Id.adapt("seaborne/school");
  private static final double CLOSE = 1.5D;
  private static final int REPATH_TICKS = 10;

  private final MobRef fish;
  private final PlayerRef player;
  private final double range;
  private final double speed;
  private final Predicate<PlayerRef> whispers;
  private int wait;

  SeaborneSchoolGoal(MobRef fish, PlayerRef player, double range, double speed, Predicate<PlayerRef> whispers) {
    this.fish = fish;
    this.player = player;
    this.range = range;
    this.speed = speed;
    this.whispers = whispers;
  }

  @Override
  public Id key() {
    return KEY;
  }

  @Override
  public Set<GoalFlag> flags() {
    return Set.of(GoalFlag.MOVE);
  }

  @Override
  public boolean shouldActivate() {
    if (!player.isOnline() || player.isDead() || !player.location().sameWorld(fish.location())
        || !player.isInWater() || !whispers.test(player)) {
      return false;
    }
    double distance = player.location().distanceSquared(fish.location());
    return distance > CLOSE * CLOSE && distance <= range * range;
  }

  @Override
  public void start() {
    wait = 0;
  }

  @Override
  public void tick() {
    if (--wait <= 0) {
      wait = REPATH_TICKS;
      fish.pathTo(player.location().add(0D, 0.4D, 0D), speed);
    }
  }

  @Override
  public void stop() {
    fish.stopPathing();
  }
}
