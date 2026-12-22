package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ThermalsTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private Skyrunner skyrunner;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aChargeComesBackAboveLavaInRange() {
    learn(1);
    heat(4, FakeBlockState.of("lava"));

    jumpAndSpend();
    nether.bench.advance(25);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void theTopLevelReachesHigherAboveTheHeat() {
    learn(1);
    heat(12, FakeBlockState.of("lava"));
    jumpAndSpend();
    nether.bench.advance(25);
    assertThat(charges()).isZero();

    learn(3);
    land();
    jumpAndSpend();
    nether.bench.advance(15);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void noChargeComesBackAboveStone() {
    learn(3);
    heat(4, FakeBlockState.of("stone"));

    jumpAndSpend();
    nether.bench.advance(25);

    assertThat(charges()).isZero();
  }

  @Test
  void anUnlitCampfireGivesNoLift() {
    learn(3);
    heat(4, FakeBlockState.of("campfire").with("lit", "false"));

    jumpAndSpend();
    nether.bench.advance(25);

    assertThat(charges()).isZero();
  }

  @Test
  void aLitCampfireLifts() {
    learn(1);
    heat(4, FakeBlockState.of("campfire").with("lit", "true"));

    jumpAndSpend();
    nether.bench.advance(25);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void leavingTheColumnRestoresGravity() {
    learn(1);
    heat(4, FakeBlockState.of("lava"));
    double base = nether.bench.player.attributeValue(Attributes.GRAVITY);

    jumpAndSpend();
    nether.bench.advance(5);
    assertThat(nether.bench.player.attributeValue(Attributes.GRAVITY)).isLessThan(base);

    nether.bench.player.moveTo(new Loc(nether.bench.world, 6.5D, SignatureBench.Y, 0.5D));
    nether.bench.advance(5);

    assertThat(nether.bench.player.attributeValue(Attributes.GRAVITY)).isEqualTo(base);
  }

  /** Learns the ability at {@code level}; the mutation resets the line, so Skyrunner is granted after it. */
  private Thermals learn(int level) {
    Thermals ability = nether.learn(AbilitySlot.THIRD, level, Thermals.class);
    skyrunner = nether.bench.upgrade("agility", Skyrunner.class, 1);
    return ability;
  }

  private void heat(int below, BlockStateRef state) {
    nether.bench.world.set(new BlockPos(0, SignatureBench.Y - below, 0), state);
  }

  private int charges() {
    return skyrunner.charges.getOrDefault(nether.bench.player.uuid(), 0);
  }

  /** Leaves the ground, which fills Skyrunner's charges, then spends them all. */
  private void jumpAndSpend() {
    nether.bench.player.setOnGround(true);
    move();
    nether.bench.player.setOnGround(false);
    move();
    skyrunner.setCharges(nether.bench.player, 0, skyrunner.getMidAirCharges(1));
  }

  private void land() {
    nether.bench.player.setOnGround(true);
    move();
    nether.bench.advance(5);
  }

  private void move() {
    Loc at = nether.bench.player.location();
    nether.bench.adapt.post(new PlayerMoveEvent(nether.bench.player, at, at));
  }
}
