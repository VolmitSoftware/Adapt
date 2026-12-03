package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Only one carried bottle fills unless the server lets every carried bottle charge. */
class ChronosBottleChargeTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private ChronosTimeInABottle adaptation;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    AdaptPlayer profile = adapt.join(player);
    adaptation = adaptation();
    profile.getData().getSkillLine("chronos").setAdaptation(adaptation, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onlyTheFirstBottleThatIsNotFullCharges() throws Exception {
    player.inventory().setItem(0, bottle());
    player.inventory().setItem(1, bottle());

    charge();

    assertThat(storedSeconds()).containsExactly(adaptation.getConfig().chargePerSecond
        + adaptation.getConfig().chargePerSecondPerLevel, 0D);
  }

  @Test
  void everyCarriedBottleChargesWhenTheServerAllowsIt() throws Exception {
    adaptation.getConfig().chargeAllCarriedBottles = true;
    player.inventory().setItem(0, bottle());
    player.inventory().setItem(1, bottle());

    charge();

    assertThat(storedSeconds()).hasSize(2).allSatisfy((Double seconds) -> assertThat(seconds).isPositive());
  }

  private static FakeItem bottle() {
    return new FakeItem(ChronoTimeBottle.ITEM.id(), 1);
  }

  private List<Double> storedSeconds() {
    return player.inventory().contents().stream()
        .filter((ItemRef item) -> item != null && ChronoTimeBottle.isBindableItem(item))
        .map(ChronoTimeBottle::getStoredSeconds).toList();
  }

  private void charge() throws Exception {
    Field field = ChronosTimeInABottle.class.getDeclaredField("bottle");
    field.setAccessible(true);
    ChronosBottle bottle = (ChronosBottle) field.get(adaptation);
    Method charge = ChronosBottle.class.getDeclaredMethod("chargeBottles", PlayerRef.class, long.class);
    charge.setAccessible(true);
    charge.invoke(bottle, player, System.currentTimeMillis());
  }

  private static ChronosTimeInABottle adaptation() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof ChronosTimeInABottle found) {
        return found;
      }
    }
    throw new IllegalStateException("Time in a Bottle is not registered");
  }
}
