package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Herbalism, second ability: Chummed Water spends bait for bonus catches. */
class ChummedWaterTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void eachCatchSpendsOneBait() {
    sea.ability(AbilitySlot.SECOND, 1, ChummedWater.class);
    sea.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("wheat_seeds"), 3));

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.player.inventory().offHand().amount()).isEqualTo(2);
  }

  @Test
  void aSureChanceGivesABonusCatch() {
    ChummedWater ability = sea.ability(AbilitySlot.SECOND, 3, ChummedWater.class);
    ability.getConfig().baseChance = 1D;
    sea.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("bread"), 1));
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 2);
    assertThat(sea.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void withoutBaitNothingIsSpent() {
    sea.ability(AbilitySlot.SECOND, 3, ChummedWater.class);
    sea.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("stick"), 3));

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.player.inventory().offHand().amount()).isEqualTo(3);
  }
  @Test
  void everySpentBaitSinksAtTheHookAndOnlyABonusRollIsMarked() {
    ChummedWater ability = sea.ability(AbilitySlot.SECOND, 1, ChummedWater.class);
    sea.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("carrot"), 3));

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      ability.getConfig().baseChance = 0D;
      sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);
      ability.getConfig().baseChance = 1D;
      sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

      List<SeaborneCueSpy.Sent> sinks = spy.named("chum_sink");
      assertThat(sinks).hasSize(2);
      assertThat(sinks.get(0).at().position().distance(new Vec3(3D, SignatureBench.Y, 0.5D))).isLessThanOrEqualTo(1D);
      assertThat(sinks.get(0).args().id("bait", null)).isEqualTo(Id.minecraft("carrot"));
      assertThat(sinks.get(0).args().flag("bonus")).isFalse();
      assertThat(sinks.get(1).args().flag("bonus")).isTrue();
    }
  }

}
