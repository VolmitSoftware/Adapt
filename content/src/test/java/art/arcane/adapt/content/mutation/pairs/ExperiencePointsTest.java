package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ExperiencePointsTest {
  private final FakePlayer player = new FakePlayer("Scholar", new Loc(new FakeWorld("xp"), 0, 64, 0));

  @Test
  void takingAcrossALevelBoundaryLandsOnTheVanillaCurve() {
    player.setLevel(2);
    player.setExpProgress(0.5F);

    int taken = ExperiencePoints.take(player, 10);

    assertThat(ExperiencePoints.pointsAt(2)).isEqualTo(16);
    assertThat(taken).isEqualTo(10);
    assertThat(player.level()).isEqualTo(1);
    assertThat(player.expProgress()).isCloseTo(5.0F / 9.0F, within(1.0E-6F));
  }

  @Test
  void takingMoreThanThePlayerHasTakesWhatThereIs() {
    player.setLevel(0);
    player.setExpProgress(3.0F / 7.0F);

    assertThat(ExperiencePoints.take(player, 50)).isEqualTo(3);
    assertThat(player.level()).isZero();
    assertThat(player.expProgress()).isZero();
  }

  @Test
  void highLevelsUseTheSteeperSegments() {
    assertThat(ExperiencePoints.pointsToNext(15)).isEqualTo(37);
    assertThat(ExperiencePoints.pointsToNext(30)).isEqualTo(112);
    assertThat(ExperiencePoints.pointsAt(30)).isEqualTo(1395);
  }

  @Test
  void mendingRepairsBeforeGiving() {
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).enchant("mending", 1).withDamage(6);
    player.setEquipment(EquipmentSlot.MAIN_HAND, pickaxe);

    int left = ExperiencePoints.giveMending(player, 10);

    assertThat(left).isEqualTo(7);
    assertThat(player.equipment(EquipmentSlot.MAIN_HAND).damage()).isZero();
    assertThat(player.totalExperience()).isEqualTo(7);
  }

  @Test
  void itemsWithoutMendingStayDamaged() {
    player.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_pickaxe", 250).withDamage(6));

    assertThat(ExperiencePoints.giveMending(player, 4)).isEqualTo(4);
    assertThat(player.equipment(EquipmentSlot.MAIN_HAND).damage()).isEqualTo(6);
  }
}
