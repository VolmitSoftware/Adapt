package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class KindledBladeTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aFireAspectHitCountsYouAsBurningForAWhile() {
    nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("fire_aspect", 1));

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isGreaterThan(4D);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isGreaterThan(4D);
  }

  @Test
  void theWindowCloses() {
    KindledBlade ability = nether.learn(AbilitySlot.SECOND, 1, KindledBlade.class);
    ability.getConfig().kindledMillisByLevel = new long[]{0L, 0L, 0L};
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("fire_aspect", 1));
    nether.bench.kit.hit(nether.bench.player, zombie, 4D, false);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void aPlainWeaponDoesNothing() {
    nether.learn(AbilitySlot.SECOND, 3, KindledBlade.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }
}
