package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Axes, second ability: Bark Sprint hardens Armor-Up plating into absorption. */
class BarkSprintTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void stoppingASprintWithAnAxeHardensThePlating() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    plating(9D);

    stopSprinting();

    assertThat(bench.player.absorption()).isEqualTo(3D);
  }

  @Test
  void theTopLevelHardensMoreUpToItsCap() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));
    plating(9D);

    stopSprinting();

    assertThat(bench.player.absorption()).isEqualTo(8D);
  }

  @Test
  void stoppingWithoutAnAxeGivesNothing() {
    learn(3);
    plating(9D);

    stopSprinting();

    assertThat(bench.player.absorption()).isZero();
  }

  private void plating(double armor) {
    AdaptAttributeService.get().apply(bench.player, AgilityArmorUp.ID.toString(), "plating", Attributes.ARMOR, armor,
        AttributeOperation.ADD_VALUE);
  }

  private void stopSprinting() {
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));
  }

  private void learn(int level) {
    bench.ability("agility", "axes", AbilitySlot.SECOND, level);
  }
}
