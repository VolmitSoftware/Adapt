package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.bukkit.platform.BukkitGoalsFactory;
import art.arcane.adapt.bukkit.platform.BukkitHosts;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.util.common.compat.PaperApi;
import art.arcane.adapt.util.common.compat.PaperCompat;
import art.arcane.adapt.bukkit.platform.BukkitPlatform;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.TaskHandle;
import org.bukkit.Location;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.memory.MemoryKey;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BukkitMobRef extends BukkitLivingRef implements MobRef {
  private static final Map<UUID, TaskHandle> HELD = new ConcurrentHashMap<>();

  public BukkitMobRef(Mob mob) {
    super(mob);
  }

  public Mob mob() {
    return (Mob) handle();
  }

  @Override
  public LivingRef target() {
    LivingEntity target = mob().getTarget();
    return target == null ? null : BukkitRefs.living(target);
  }

  @Override
  public void setTarget(LivingRef target) {
    BukkitBrainTargets.setTarget(mob(), target == null ? null : BukkitRefs.living(target));
  }

  @Override
  public boolean isAware() {
    return mob().isAware();
  }

  @Override
  public void setAware(boolean aware) {
    mob().setAware(aware);
  }

  @Override
  public boolean pathTo(Loc destination, double speed) {
    Location target = BukkitRefs.location(destination);
    return target != null && PaperCompat.pathfindTo(mob(), target, speed);
  }

  @Override
  public boolean hasPath() {
    return PaperCompat.hasPath(mob());
  }

  @Override
  public void stopPathing() {
    PaperCompat.stopPathfinding(mob());
  }

  @Override
  public void lookAt(Loc target) {
    Location location = BukkitRefs.location(target);
    if (location != null) {
      PaperApi.lookAt(mob(), location);
    }
  }

  @Override
  public boolean rangedAttack(LivingRef target) {
    LivingEntity living = target == null ? null : BukkitRefs.living(target);
    return living != null && PaperCompat.rangedAttack(mob(), living);
  }

  @Override
  public boolean isPlayerCreated() {
    return mob() instanceof IronGolem golem && golem.isPlayerCreated();
  }

  @Override
  public void setPlayerCreated(boolean created) {
    if (mob() instanceof IronGolem golem) {
      golem.setPlayerCreated(created);
    }
  }

  @Override
  public int weatheringStage() {
    return PaperCompat.weatheringStage(mob());
  }

  @Override
  public boolean isWaxed() {
    return PaperCompat.copperWaxed(mob());
  }

  @Override
  public void setWeathering(int stage, boolean waxed) {
    PaperCompat.restoreCopper(mob(), stage, waxed);
  }

  @Override
  public CopperGolemState copperGolemState() {
    return PaperApi.isPaper() ? PaperCopperGolems.state(mob()) : CopperGolemState.IDLE;
  }

  @Override
  public void setCopperGolemState(CopperGolemState state) {
    if (PaperApi.isPaper()) {
      PaperCopperGolems.setState(mob(), state);
    }
  }

  @Override
  public void setBurnsInDaylight(boolean burns) {
    if (mob() instanceof AbstractSkeleton skeleton) {
      PaperCompat.setShouldBurnInDay(skeleton, burns);
    } else if (mob() instanceof Zombie zombie) {
      PaperApi.setShouldBurnInDay(zombie, burns);
    }
  }

  @Override
  public boolean commandAttack(LivingRef target, int ticks) {
    LivingEntity living = target == null ? null : BukkitRefs.living(target);
    if (living == null || !living.isValid() || !mob().isValid()) {
      return false;
    }
    Mob mob = mob();
    BukkitBrainTargets.setTarget(mob, living);
    if (mob instanceof PiglinAbstract || mob instanceof Hoglin) {
      mob.setMemory(MemoryKey.ANGRY_AT, living.getUniqueId());
    }
    TaskHandle previous = HELD.remove(mob.getUniqueId());
    if (previous != null) {
      previous.cancel();
    }
    AdaptScheduler scheduler = BukkitPlatform.scheduler();
    if (scheduler == null || ticks <= 1) {
      return true;
    }
    UUID id = mob.getUniqueId();
    int[] left = {ticks};
    TaskHandle[] handle = new TaskHandle[1];
    handle[0] = scheduler.repeatEntity(this, () -> {
      if (--left[0] <= 0 || !living.isValid() || living.isDead()) {
        handle[0].cancel();
        HELD.remove(id, handle[0]);
        return;
      }
      if (mob().getTarget() != living) {
        BukkitBrainTargets.setTarget(mob(), living);
      }
    }, 1L, 1L, () -> HELD.remove(id));
    HELD.put(id, handle[0]);
    return true;
  }

  @Override
  public boolean delayAttack(int ticks) {
    if (ticks <= 0) {
      return false;
    }
    if (mob() instanceof Creeper creeper) {
      creeper.setFuseTicks(Math.max(0, creeper.getFuseTicks() - ticks));
      return true;
    }
    return false;
  }

  @Override
  public int fuse() {
    return mob() instanceof Creeper creeper ? creeper.getFuseTicks() : 0;
  }

  @Override
  public boolean resetFuse() {
    if (mob() instanceof Creeper creeper) {
      creeper.setFuseTicks(0);
      return true;
    }
    return false;
  }

  @Override
  public boolean setMaxFuse(int ticks) {
    if (mob() instanceof Creeper creeper) {
      creeper.setMaxFuseTicks(Math.max(1, ticks));
      return true;
    }
    return false;
  }

  @Override
  public MobGoalsRef goals() {
    BukkitGoalsFactory factory = BukkitHosts.goals();
    if (factory == null) {
      throw new IllegalStateException("No mob goals factory registered in BukkitHosts");
    }
    return factory.goals(mob());
  }
}
