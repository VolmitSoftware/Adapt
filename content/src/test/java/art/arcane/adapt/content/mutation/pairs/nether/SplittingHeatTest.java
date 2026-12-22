package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Nether leading Axes, third ability: Splitting Heat chops an incoming shot into a cone of embers. */
class SplittingHeatTest {
  private static final Vec3 AT_THE_PLAYER = new Vec3(0D, 0D, -1.5D);

  @TempDir
  Path data;

  private NetherBench nether;
  private FakeLiving ahead;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAxes.class, "axes");
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    ahead = nether.zombie(0.5D, 4.5D);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void anArrowInRangeIsDestroyedAndTheConeFires() {
    nether.learn(AbilitySlot.THIRD, 1, SplittingHeat.class);
    FakeProjectile arrow = shot("arrow", 2.5D, AT_THE_PLAYER);

    swing();

    assertThat(arrow.isValid()).isFalse();
    assertThat(ahead.damageTaken()).isCloseTo(Math.ceil(2D * 1.5D) * 1.5D, within(1.0E-9D));
    assertThat(NetherBurn.state(ahead)).isNotNull();
  }

  @Test
  void aCaughtArrowDropsNoItem() {
    nether.learn(AbilitySlot.THIRD, 1, SplittingHeat.class);
    shot("arrow", 2.5D, AT_THE_PLAYER);

    swing();
    nether.bench.advance(5);

    for (EntityRef entity : nether.bench.world.entities()) {
      assertThat(entity).isNotInstanceOf(ItemEntityRef.class);
    }
  }

  @Test
  void aFireballBurstsForOneAndAHalfTimesItsDamage() {
    nether.learn(AbilitySlot.THIRD, 1, SplittingHeat.class);
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2.5D));
    fireball.setVelocity(AT_THE_PLAYER);

    swing();

    assertThat(fireball.isValid()).isFalse();
    assertThat(ahead.damageTaken()).isCloseTo(9D, within(1.0E-9D));
  }

  @Test
  void theCooldownBlocksASecondCatch() {
    nether.learn(AbilitySlot.THIRD, 1, SplittingHeat.class);
    shot("arrow", 2.5D, AT_THE_PLAYER);
    swing();
    FakeProjectile second = shot("arrow", 2.5D, AT_THE_PLAYER);

    swing();

    assertThat(second.isValid()).isTrue();
  }

  @Test
  void aShotFlyingAwayIsIgnored() {
    nether.learn(AbilitySlot.THIRD, 3, SplittingHeat.class);
    FakeProjectile arrow = shot("arrow", 2.5D, new Vec3(0D, 0D, 1.5D));

    swing();

    assertThat(arrow.isValid()).isTrue();
    assertThat(ahead.damageTaken()).isZero();
  }

  @Test
  void theCatchRangeGrowsWithLevel() {
    nether.learn(AbilitySlot.THIRD, 1, SplittingHeat.class);
    FakeProjectile far = shot("arrow", 4.5D, AT_THE_PLAYER);
    swing();
    assertThat(far.isValid()).isTrue();

    nether.learn(AbilitySlot.THIRD, 3, SplittingHeat.class);
    swing();

    assertThat(far.isValid()).isFalse();
  }

  @Test
  void aTridentIsNotCaught() {
    nether.learn(AbilitySlot.THIRD, 3, SplittingHeat.class);
    FakeProjectile trident = shot("trident", 2.5D, AT_THE_PLAYER);

    swing();

    assertThat(trident.isValid()).isTrue();
  }

  /** A shot of {@code type} from a skeleton, {@code z} blocks in front of the player at chest height, flying along {@code velocity}. */
  private FakeProjectile shot(String type, double z, Vec3 velocity) {
    FakeLiving skeleton = nether.mob("skeleton", 0.5D, 12D);
    FakeProjectile shot = nether.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, z)));
    shot.setShooter(skeleton);
    shot.setVelocity(velocity);
    return shot;
  }

  private void swing() {
    nether.bench.adapt.post(new PlayerAnimationEvent(nether.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
  }
}
