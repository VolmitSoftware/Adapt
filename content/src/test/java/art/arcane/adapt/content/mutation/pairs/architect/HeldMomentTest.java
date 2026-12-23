package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.BurningCreeper;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Chronos, third ability: Held Moment freezes the hostiles beside a placed block. */
class HeldMomentTest {
  private static final int Y = SignatureBench.Y;
  private static final double SPEED = 0.25D;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private Clock clock;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "chronos", SkillChronos.class);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(rig.bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = rig.zombie(x, Y, z);
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, SPEED);
    zombie.setVelocity(new Vec3(0.3D, 0D, 0D));
    return zombie;
  }

  private static boolean frozen(FakeLiving mob) {
    return mob.attributeValue(Attributes.MOVEMENT_SPEED) < SPEED && mob.velocity().equals(Vec3.ZERO);
  }

  @Test
  void aBlockPlacedBesideAZombieFreezesItAtLevelOne() {
    rig.learn(AbilitySlot.THIRD, 1, HeldMoment.class);
    FakeLiving zombie = zombie(3.5D, 0.5D);

    rig.place(2, Y, 0, "cobblestone");

    assertThat(frozen(zombie)).isTrue();
  }

  @Test
  void aLitCreeperDoesNotExplodeWhileHeld() {
    rig.learn(AbilitySlot.THIRD, 1, HeldMoment.class);
    BurningCreeper creeper = BurningCreeper.at(rig.bench.world, 3.5D, Y, 0.5D, 10);

    rig.place(2, Y, 0, "cobblestone");
    creeper.burn(() -> rig.bench.advance(1), 40);

    assertThat(creeper.exploded()).isFalse();
  }

  @Test
  void theTopLevelReachesAMobTheFirstLevelDoesNot() {
    rig.learn(AbilitySlot.THIRD, 1, HeldMoment.class);
    FakeLiving near = zombie(3.0D, 2.5D);
    rig.place(0, Y, 2, "cobblestone");
    assertThat(frozen(near)).isFalse();

    rig.bench.kit.learn("architect", "chronos", AbilitySlot.THIRD, 3);
    rig.place(0, Y, 3, "cobblestone");
    assertThat(frozen(near)).isTrue();
  }

  @Test
  void bossesAreSlowedButNeverFrozen() {
    rig.learn(AbilitySlot.THIRD, 3, HeldMoment.class);
    FakeLiving wither = zombie(3.5D, 0.5D);
    wither.trait(EntityTrait.BOSS);

    rig.place(2, Y, 0, "cobblestone");

    assertThat(frozen(wither)).isFalse();
    assertThat(wither.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void theSameMobCannotBeHeldAgainForFifteenSeconds() throws ReflectiveOperationException {
    HeldMoment moment = rig.learn(AbilitySlot.THIRD, 3, HeldMoment.class);
    Field cooldown = PairAbility.Config.class.getDeclaredField("cooldownMillisByLevel");
    cooldown.setAccessible(true);
    cooldown.set(moment.getConfig(), new long[]{0L, 0L, 0L});
    FakeLiving first = zombie(3.5D, 0.5D);
    rig.place(2, Y, 0, "cobblestone");
    assertThat(frozen(first)).isTrue();
    rig.bench.advance(80);
    clock.advance(11_000L);
    first.setVelocity(new Vec3(0.3D, 0D, 0D));
    FakeLiving second = zombie(3.5D, 1.5D);

    rig.place(2, Y, 1, "cobblestone");

    assertThat(frozen(second)).isTrue();
    assertThat(frozen(first)).isFalse();
  }

  @Test
  void placingAndBreakingInARowFiresOncePerCooldown() {
    rig.learn(AbilitySlot.THIRD, 3, HeldMoment.class);
    zombie(3.5D, 0.5D);
    rig.place(2, Y, 0, "cobblestone");
    rig.bench.breakBlock(rig.bench.world.blockAt(2, Y, 0));
    FakeLiving second = zombie(3.5D, 1.5D);

    rig.place(2, Y, 1, "cobblestone");

    assertThat(frozen(second)).isFalse();
  }

  @Test
  void playersBesideTheBlockGetSlownessTwoOnly() {
    rig.learn(AbilitySlot.THIRD, 3, HeldMoment.class);
    zombie(3.5D, 0.5D);
    FakePlayer other = rig.bench.platform.player("Other", 2.5D, Y, 1.5D);
    other.setVelocity(new Vec3(0.3D, 0D, 0D));

    rig.place(2, Y, 0, "cobblestone");

    assertThat(other.hasEffect(SLOWNESS)).isTrue();
    assertThat(other.velocity()).isNotEqualTo(Vec3.ZERO);
  }

  @Test
  void aShotPassingTheFrozenMobHangsForTheFreeze() {
    rig.learn(AbilitySlot.THIRD, 1, HeldMoment.class);
    zombie(3.5D, 0.5D);
    FakeLiving skeleton = rig.bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(rig.bench.world, 12.5D, Y, 0.5D)));
    rig.place(2, Y, 0, "cobblestone");
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(rig.bench.world, 4.2D, Y + 0.8D,
        0.5D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(-1D, 0D, 0D));

    rig.bench.advance(2);

    assertThat(TemporalFreezeRegistry.isFrozen(arrow)).isTrue();
    rig.bench.advance(60);
    assertThat(TemporalFreezeRegistry.isFrozen(arrow)).isFalse();
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
