package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MudClodTest {
  private static final double PLAIN_CLOD = 3.312D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExcavationClodHurler hurler;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillHunter.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    FakeLiving zombie = Ground.clods(bench, "hunter", AbilitySlot.THIRD, level);
    hurler = Ground.find(bench, ExcavationClodHurler.class);
    if (level > 0) {
      assertThat(bench.handler("excavation", "hunter", AbilitySlot.THIRD, MudClod.class)).isNotNull();
    }
    return zombie;
  }

  @Test
  void aMudClodSlowsAndTheNextHitIsFocused() {
    FakeLiving zombie = learn(1);

    Ground.clodAt(bench, zombie, "mud");
    double hit = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(30);
    assertThat(hit).isCloseTo(4.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelPutsThreeStacksOnAClayClod() {
    FakeLiving zombie = learn(3);

    Ground.clodAt(bench, zombie, "clay");

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(70);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isCloseTo(5.8D, within(1.0E-9D));
  }

  @Test
  void aDryDirtClodDoesNotStick() {
    FakeLiving zombie = learn(3);
    bench.world.weather(false, false);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("slowness"))).isNull();
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aDirtClodThrownInTheRainSlowsAndMarks() {
    FakeLiving zombie = learn(1);
    bench.world.weather(true, false);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(30);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isCloseTo(4.6D, within(1.0E-9D));
  }

  @Test
  void rainThatDoesNotFallWhereYouStandLeavesTheClodDry() {
    FakeLiving zombie = learn(1);
    bench.world.weather(true, false).rainFalls(false);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("slowness"))).isNull();
  }

  @Test
  void aSandClodDugNextToWaterSlowsAndMarks() {
    FakeLiving zombie = learn(1);
    bench.world.weather(false, false);
    bench.world.set(1, 60, 1, "water");

    Ground.clodAt(bench, zombie, "sand");

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(30);
  }

  @Test
  void aPlaneBreakBeforeTheClodLandsKeepsTheWetDig() {
    FakeLiving zombie = learn(1);
    bench.world.weather(false, false);
    bench.world.set(1, 60, 1, "water");

    Ground.dig(bench, 0, 60, 1, "sand");
    ProjectileRef ball = Ground.onlyBall(bench);
    BlockRef plane = bench.world.set(0, 60, 2, "dirt").blockAt(0, 60, 2);
    assertThat(BonusBreaks.breakBlock(bench.player, plane, 0)).isTrue();
    bench.adapt.post(new ProjectileHitEvent(ball, zombie, null, null));
    bench.advance(20);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(30);
  }

  @Test
  void aDirtClodThrownStandingInWaterSlowsAndMarks() {
    FakeLiving zombie = learn(1);
    bench.world.weather(false, false);
    bench.player.setInWater(true);

    Ground.clodAt(bench, zombie, "dirt");

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(30);
  }
}
