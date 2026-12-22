package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunted game is the large quarry plus the elite mobs, the set the mutations that answer big game read. */
class HunterBigGameHunterGameTest {
  @TempDir
  Path data;

  @Test
  void largeQuarryAndEliteMobsAreHuntedGame() {
    FakeWorld world = TestPlatform.builder(data).build().world();

    assertThat(HunterBigGameHunter.isHuntedGame(mob(world, "ravager"))).isTrue();
    assertThat(HunterBigGameHunter.isHuntedGame(mob(world, "hoglin"))).isTrue();
    assertThat(HunterBigGameHunter.isHuntedGame(mob(world, "breeze"))).isTrue();
  }

  @Test
  void anyBossIsHuntedGame() {
    FakeLiving boss = mob(TestPlatform.builder(data).build().world(), "zombie");
    boss.trait(EntityTrait.BOSS);

    assertThat(HunterBigGameHunter.isHuntedGame(boss)).isTrue();
  }

  @Test
  void ordinaryMobsAreNotHuntedGame() {
    FakeWorld world = TestPlatform.builder(data).build().world();

    assertThat(HunterBigGameHunter.isHuntedGame(mob(world, "zombie"))).isFalse();
    assertThat(HunterBigGameHunter.isHuntedGame(mob(world, "cow"))).isFalse();
  }

  @Test
  void eliteGameIsTheTierBelowLargeQuarry() {
    assertThat(HunterBigGameHunter.isEliteGame(Id.minecraft("piglin_brute"))).isTrue();
    assertThat(HunterBigGameHunter.isEliteGame(Id.minecraft("ravager"))).isFalse();
    assertThat(HunterBigGameHunter.isEliteGame(Id.minecraft("zombie"))).isFalse();
  }

  private static FakeLiving mob(FakeWorld world, String type) {
    return world.add(new FakeLiving(Id.minecraft(type), new Loc(world, 0.5D, 61D, 0.5D)));
  }
}
