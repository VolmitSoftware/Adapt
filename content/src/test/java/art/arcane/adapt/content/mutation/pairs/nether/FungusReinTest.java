package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class FungusReinTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void yourStriderEatsAFungusForSpeed() {
    FungusRein ability = nether.learn(AbilitySlot.SECOND, 1, FungusRein.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    nether.bench.player.inventory().addItem(FakeItem.of("warped_fungus").copyWithAmount(2));

    ability.ride(nether.riding(strider));

    assertThat(nether.bench.count(FungusRein.WARPED_FUNGUS)).isEqualTo(1);
  }

  @Test
  void itEatsAtMostOncePerCooldown() {
    FungusRein ability = nether.learn(AbilitySlot.SECOND, 3, FungusRein.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    nether.bench.player.inventory().addItem(FakeItem.of("warped_fungus").copyWithAmount(3));
    FakePlayer rider = nether.riding(strider);

    ability.ride(rider);
    ability.ride(rider);

    assertThat(nether.bench.count(FungusRein.WARPED_FUNGUS)).isEqualTo(2);
  }

  @Test
  void onFootNothingIsEaten() {
    FungusRein ability = nether.learn(AbilitySlot.SECOND, 3, FungusRein.class);
    nether.bench.player.inventory().addItem(FakeItem.of("warped_fungus").copyWithAmount(2));

    ability.ride(nether.bench.player);

    assertThat(nether.bench.count(FungusRein.WARPED_FUNGUS)).isEqualTo(2);
  }
}
