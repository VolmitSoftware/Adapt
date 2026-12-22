package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalEntry;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RootsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PairAbility<?> owner;
  private final Roots.Watch watch = new Roots.Watch();
  private final List<Mob> mobs = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    owner = owner(bench);
  }

  @AfterEach
  void stop() {
    for (Mob mob : mobs) {
      Roots.release(mob);
    }
    bench.close();
  }

  @Test
  void aZombieIsRootedForItsTicksThenFree() {
    Mob zombie = mob("zombie", 2D);
    zombie.setVelocity(new Vec3(0.4D, 0.3D, -0.2D));

    assertThat(Roots.apply(owner, zombie, 40, bench.player, 0D)).isTrue();

    assertThat(Roots.rooted(zombie)).isTrue();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).hasSize(1);
    assertThat(zombie.modifiers(Attributes.JUMP_STRENGTH)).hasSize(1);
    assertThat(zombie.velocity()).isEqualTo(new Vec3(0D, 0.3D, 0D));
    bench.advance(39);
    assertThat(Roots.rooted(zombie)).isTrue();
    bench.advance(2);

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(zombie.modifiers(Attributes.JUMP_STRENGTH)).isEmpty();
  }

  @Test
  void withoutAJumpAttributeTheRootHoldsItDown() {
    Mob zombie = mob("zombie", 2D);
    zombie.withoutAttributes(Attributes.JUMP_STRENGTH);
    zombie.setVelocity(new Vec3(0.4D, 0.3D, 0D));

    Roots.apply(owner, zombie, 40, bench.player, 0D);

    assertThat(zombie.velocity()).isEqualTo(new Vec3(0D, 0D, 0D));
  }

  @Test
  void playersBossesAndClaimedCreaturesAreRefused() {
    FakePlayer other = bench.platform.player("Other", 3D, SignatureBench.Y, 0D);
    Mob named = mob("zombie", 4D);
    named.setCustomName("Steve", true);

    assertThat(Roots.apply(owner, other, 40, bench.player, 0D)).isFalse();
    assertThat(Roots.daze(owner, other, 40, bench.player)).isFalse();
    assertThat(Roots.apply(owner, mob("warden", 5D), 40, bench.player, 0D)).isFalse();
    assertThat(Roots.apply(owner, mob("elder_guardian", 6D), 40, bench.player, 0D)).isFalse();
    assertThat(Roots.apply(owner, named, 40, bench.player, 0D)).isFalse();
    assertThat(Roots.rooted(other)).isFalse();
  }

  @Test
  void thornDamageLandsEachSecondCreditedToThePlayer() {
    Mob zombie = mob("zombie", 2D);

    Roots.apply(owner, zombie, 60, bench.player, 2D);
    bench.advance(20);

    assertThat(zombie.damageTaken()).isEqualTo(2D);
    assertThat(zombie.lastSource).isEqualTo(bench.player);
    bench.advance(60);
    assertThat(zombie.damageTaken()).isEqualTo(4D);
  }

  @Test
  void aSecondRootKeepsTheLongerTimeAndNeverStacks() {
    Mob zombie = mob("zombie", 2D);

    Roots.apply(owner, zombie, 60, bench.player, 0D);
    bench.advance(10);
    assertThat(Roots.apply(owner, zombie, 20, bench.player, 0D)).isTrue();

    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).hasSize(1);
    bench.advance(40);
    assertThat(Roots.rooted(zombie)).isTrue();
    bench.advance(15);
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void aRootedMobDoesNotSuffocateAndRemovalReleasesIt() {
    Mob zombie = mob("zombie", 2D);
    Roots.apply(owner, zombie, 60, bench.player, 0D);
    EntityDamageEvent choke = new EntityDamageEvent(zombie, DamageCause.SUFFOCATION, Id.minecraft("in_wall"), 1D,
        FinalDamage.IDENTITY);

    watch.on(choke);
    assertThat(choke.isCancelled()).isTrue();

    watch.on(new EntityRemoveEvent(zombie, EntityRemoveEvent.Cause.UNLOAD));
    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void aDazeTurnsTheMobOffAndBackOn() {
    Mob zombie = mob("zombie", 2D);
    zombie.setTarget(bench.player);

    assertThat(Roots.daze(owner, zombie, 30, bench.player)).isTrue();

    assertThat(zombie.isAware()).isFalse();
    assertThat(zombie.target()).isNull();
    assertThat(Roots.dazed(zombie)).isTrue();
    bench.advance(31);
    assertThat(zombie.isAware()).isTrue();
    assertThat(Roots.dazed(zombie)).isFalse();
    assertThat(zombie.data().hasAny(Id.adapt("roots_dazed"))).isFalse();
  }

  @Test
  void aMobAnotherAbilityHoldsUnawareIsNotDazed() {
    Mob zombie = mob("zombie", 2D);
    zombie.setAware(false);

    assertThat(Roots.daze(owner, zombie, 30, bench.player)).isFalse();
    bench.advance(31);
    assertThat(zombie.isAware()).isFalse();
  }

  @Test
  void aMobACrashLeftDazedWakesWhenItLoads() {
    Mob zombie = mob("zombie", 2D);
    zombie.setAware(false);
    zombie.data().set(DataKey.adapt("roots_dazed", DataCodecs.BYTE), (byte) 1);

    watch.on(new EntityWorldEvent(zombie, EntityWorldEvent.Phase.ADD));

    assertThat(zombie.isAware()).isTrue();
    assertThat(zombie.data().hasAny(Id.adapt("roots_dazed"))).isFalse();
  }

  private Mob mob(String type, double x) {
    Mob mob = Mob.at(bench.platform, type, x);
    mobs.add(mob);
    return mob;
  }

  static PairAbility<?> owner(SignatureBench bench) {
    bench.ability("architect", "chronos", AbilitySlot.FIRST, 1);
    return (PairAbility<?>) bench.kit.adaptation("architect", "chronos", AbilitySlot.FIRST).getSignature();
  }

  /** A mob fake for the status helpers: keeps its target, awareness, path, goals and the last damage source. */
  static class Mob extends FakeLiving implements MobRef {
    EntityRef lastSource;
    Loc pathedTo;
    private LivingRef target;
    private boolean aware = true;
    private final Goals goals = new Goals();

    Mob(Id type, Loc at) {
      super(type, at);
    }

    static Mob at(TestPlatform platform, String type, double x) {
      Mob mob = platform.world().add(new Mob(Id.minecraft(type), new Loc(platform.world(), x, SignatureBench.Y, 0D)));
      mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
      mob.setHealth(20D);
      platform.host().track(mob);
      return mob;
    }

    Goals goalList() {
      return goals;
    }

    @Override
    public void damage(double amount, EntityRef source) {
      lastSource = source;
      super.damage(amount, source);
    }

    @Override
    public double maxHealth() {
      return attributeValue(Attributes.MAX_HEALTH);
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return aware;
    }

    @Override
    public void setAware(boolean aware) {
      this.aware = aware;
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      pathedTo = destination;
      return true;
    }

    @Override
    public boolean hasPath() {
      return pathedTo != null;
    }

    @Override
    public void stopPathing() {
      pathedTo = null;
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return false;
    }

    @Override
    public void setPlayerCreated(boolean created) {
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return CopperGolemState.IDLE;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return goals;
    }
  }

  /** Installed Adapt goals of a {@link Mob}, in insertion order. */
  static final class Goals implements MobGoalsRef {
    private final List<GoalEntry> installed = new ArrayList<>();

    List<AdaptGoal> adapt() {
      return installed.stream().map((GoalEntry entry) -> (AdaptGoal) entry.unwrap()).toList();
    }

    @Override
    public List<GoalEntry> all() {
      return List.copyOf(installed);
    }

    @Override
    public List<GoalEntry> withKey(Id key) {
      return installed.stream().filter((GoalEntry entry) -> entry.key().equals(key)).toList();
    }

    @Override
    public GoalEntry add(int priority, AdaptGoal goal) {
      GoalEntry entry = new GoalEntry() {
        @Override
        public Id key() {
          return goal.key();
        }

        @Override
        public int priority() {
          return priority;
        }

        @Override
        public Set<GoalFlag> flags() {
          return goal.flags();
        }

        @Override
        public boolean isCustom() {
          return true;
        }

        @Override
        public Object unwrap() {
          return goal;
        }
      };
      installed.add(entry);
      return entry;
    }

    @Override
    public void restore(GoalEntry entry) {
      installed.add(entry);
    }

    @Override
    public void restore(GoalEntry entry, int priority) {
      installed.add(entry);
    }

    @Override
    public void remove(GoalEntry entry) {
      installed.remove(entry);
    }

    @Override
    public List<GoalEntry> removeAll(Id key) {
      List<GoalEntry> removed = withKey(key);
      installed.removeAll(removed);
      return removed;
    }

    @Override
    public boolean has(Id key) {
      return !withKey(key).isEmpty();
    }
  }
}
