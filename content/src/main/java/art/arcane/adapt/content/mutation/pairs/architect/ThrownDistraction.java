package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Architect leading Stealth, third ability: a Brickbat that lands without hitting anything makes a noise where it falls,
 * and nearby hostiles that are not after you walk over to look.
 */
public final class ThrownDistraction extends PairAbility<ThrownDistraction.Config> {
  private static final Id GOAL = Id.adapt("architect/investigate_noise");
  private static final int INVESTIGATE_PRIORITY = 2;
  private static final int GOAL_SPARE_TICKS = 20;
  private static final int LOOK_EVERY_TICKS = 30;
  private static final double ARRIVED_SQUARED = 2.25D;

  public ThrownDistraction(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
    BrickbatHits.onModded(Id.adapt("architect/thrown_distraction"), this::seen);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lureByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    if (e.hitEntity() == null) {
      seen(BrickbatHits.of(e));
    }
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() == null && getActiveLevel(hit.thrower()) > 0) {
      fire(hit.thrower(), null, hit.impact(), false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrickbatHits.Throw hit = context(BrickbatHits.Throw.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    Loc spot = hit.impact();
    double reach = byLevel(getConfig().lureByLevel, use.level());
    int lured = 0;
    for (EntityRef entity : spot.world().entitiesIn(Box.around(spot.position(), reach, 4D, reach),
        (EntityRef candidate) -> candidate.has(EntityTrait.ENEMY))) {
      if (lured >= getConfig().maxLured) {
        break;
      }
      if (entity instanceof MobRef mob && (mob.target() == null || !mob.target().uuid().equals(use.player().uuid()))) {
        if (Declarations.registered()) {
          AdaptApi.scheduler().runEntity(mob, () -> investigate(mob, spot));
        } else {
          AdaptApi.scheduler().runEntity(mob, () -> {
            mob.setTarget(null);
            mob.pathTo(spot, 1.0D);
          });
        }
        lured++;
      }
    }
    cue(spot, FxCue.of(ArchitectDeclarations.Cues.SOUND_RING), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, use.player(),
        (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_STONE_HIT, 1.0F, 0.6F));
    return lured > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Installs a goal that walks the mob to the noise and has it look around there before it goes back to its own. */
  private void investigate(MobRef mob, Loc spot) {
    if (!mob.isValid()) {
      return;
    }
    MobGoalsRef goals = mob.goals();
    goals.removeAll(GOAL);
    mob.setTarget(null);
    goals.add(INVESTIGATE_PRIORITY, new Investigate(mob, spot, new int[]{0}, getConfig().investigateTicks));
    AdaptApi.scheduler().runEntity(mob, () -> {
      if (mob.isValid()) {
        mob.goals().removeAll(GOAL);
      }
    }, getConfig().investigateTicks + GOAL_SPARE_TICKS);
  }

  /** Walks to the noise, then stands and looks about until its time runs out; any target ends it. */
  private record Investigate(MobRef mob, Loc spot, int[] ticks, int limit) implements AdaptGoal {
    @Override
    public Id key() {
      return GOAL;
    }

    @Override
    public Set<GoalFlag> flags() {
      return EnumSet.of(GoalFlag.MOVE, GoalFlag.LOOK);
    }

    @Override
    public boolean shouldActivate() {
      return mob.target() == null && ticks[0] < limit && spot.world().equals(mob.world());
    }

    @Override
    public void start() {
      mob.pathTo(spot, 1.0D);
    }

    @Override
    public void tick() {
      ticks[0] += 2;
      if (mob.location().position().distanceSquared(spot.position()) > ARRIVED_SQUARED) {
        if (!mob.hasPath()) {
          mob.pathTo(spot, 1.0D);
        }
        return;
      }
      mob.stopPathing();
      if (ticks[0] % LOOK_EVERY_TICKS < 2) {
        double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2D);
        mob.lookAt(spot.add(Math.cos(angle) * 4D, 1D, Math.sin(angle) * 4D));
      }
    }

    @Override
    public void stop() {
      mob.stopPathing();
    }
  }

  @ConfigDescription("A Brickbat landing on empty ground lures nearby hostiles to the spot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the noise lures hostiles at levels 1, 2 and 3, in blocks.", impact = "Higher values pull mobs from farther.")
    double[] lureByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most hostiles one throw lures.", impact = "Higher values move more mobs at more cost.")
    int maxLured = 8;
    @ConfigDoc(value = "Ticks a lured hostile spends walking to the noise and looking around it, where mobs take custom goals.", impact = "Higher values keep mobs searching longer.")
    int investigateTicks = 160;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
