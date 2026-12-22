package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * One Siege Ladder ramp: laid a few blocks a tick from the golem's feet up to the open cell beside its target, held
 * while the fight lasts, then taken down top first after the fade. Every block is a {@link TemporaryTerrain} cell, so
 * it drops nothing and is gone after a crash, a chunk unload or the owner logging out.
 */
final class SiegeRamp {
  private static final int LIFE_PAD_TICKS = 40;
  private static final int HOLD_STEP_TICKS = 20;
  private static final double CLIMB_SPEED = 1.0D;
  private static final TemporaryTerrain.Rules RULES = new TemporaryTerrain.Rules(true, true, 1, false, true, null);

  private final SiegeLadder ability;
  private final TemporaryTerrain terrain;
  private final PlayerRef owner;
  private final GolemHandle golem;
  private final LivingRef target;
  private final RampPlan plan;
  private final int level;
  private final List<TemporaryTerrain.Lease> leases = new ArrayList<>();
  private final List<BlockRef> laidBlocks = new ArrayList<>();
  private double budget;
  private int age;
  private boolean building = true;
  private boolean fading;
  private @Nullable TaskHandle task;

  SiegeRamp(SiegeLadder ability, TemporaryTerrain terrain, PlayerRef owner, GolemHandle golem, LivingRef target,
            RampPlan plan, int level) {
    this.ability = ability;
    this.terrain = terrain;
    this.owner = owner;
    this.golem = golem;
    this.target = target;
    this.plan = plan;
    this.level = level;
  }

  boolean start() {
    task = AdaptApi.scheduler().repeatEntity(golem.entity(), this::tick, 0L, 1L, this::cancel);
    return task != null;
  }

  private void tick() {
    if (fading) {
      return;
    }
    age++;
    if (building) {
      build();
    } else if (age % HOLD_STEP_TICKS == 0 && fighting()) {
      for (TemporaryTerrain.Lease lease : leases) {
        lease.extend(HOLD_STEP_TICKS);
      }
      climb();
    }
    if (!fighting()) {
      fade();
    }
  }

  private void build() {
    BlockStateRef state = ability.rampState();
    MobRef body = golem.entity();
    budget += PairAbility.byLevel(ability.getConfig().rateByLevel, level) / 20D;
    int life = ability.getConfig().fadeTicks + LIFE_PAD_TICKS;
    while (budget >= 1D && laidBlocks.size() < plan.supports().size()) {
      BlockRef cell = plan.supports().get(laidBlocks.size());
      TemporaryTerrain.Lease lease = terrain.place(owner, List.of(new TemporaryTerrain.BlockChange(cell, state)), life, RULES);
      if (lease == null || lease.cells().isEmpty()) {
        ability.giveUp(golem, target);
        building = false;
        fade();
        return;
      }
      leases.add(lease);
      laidBlocks.add(cell);
      budget -= 1D;
      body.lookAt(cell.center());
      ability.blockCue(owner, cell, false);
    }
    if (laidBlocks.size() >= plan.supports().size()) {
      building = false;
      climb();
      ability.climbed(owner, golem, target, plan.stand().y(), level);
    }
  }

  private void climb() {
    golem.entity().pathTo(plan.stand().location().add(0.5D, 0D, 0.5D), CLIMB_SPEED);
  }

  private boolean fighting() {
    MobRef body = golem.entity();
    LivingRef held = body == null ? null : body.target();
    return Golems.awake(golem) && owner.isOnline() && target.isValid() && !target.isDead() && held != null
        && held.uuid().equals(target.uuid());
  }

  /** After the fade the ramp comes down from the top, a block every few ticks. */
  private void fade() {
    if (fading) {
      return;
    }
    fading = true;
    stopTask();
    int stagger = Math.max(1, ability.getConfig().collapseStaggerTicks);
    for (int i = leases.size() - 1, step = 0; i >= 0; i--, step++) {
      TemporaryTerrain.Lease lease = leases.get(i);
      BlockRef cell = laidBlocks.get(i);
      long delay = ability.getConfig().fadeTicks + ((long) step * stagger);
      if (!AdaptApi.scheduler().runAt(cell.location(), () -> collapse(lease, cell), delay)) {
        lease.release();
      }
    }
    AdaptApi.scheduler().runGlobal(() -> ability.ended(golem),
        ability.getConfig().fadeTicks + ((long) leases.size() * stagger) + 1L);
  }

  private void collapse(TemporaryTerrain.Lease lease, BlockRef cell) {
    if (lease.live() && !lease.cells().isEmpty()) {
      ability.blockCue(owner, cell, true);
    }
    lease.release();
  }

  /** Takes the ramp down at once: the golem is gone or the ability stops. */
  void cancel() {
    fading = true;
    stopTask();
    for (TemporaryTerrain.Lease lease : leases) {
      lease.release();
    }
    ability.ended(golem);
  }

  private void stopTask() {
    TaskHandle running = task;
    task = null;
    if (running != null) {
      running.cancel();
    }
  }
}
