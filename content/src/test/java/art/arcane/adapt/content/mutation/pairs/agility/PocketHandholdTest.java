package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Architect, second ability: Pocket Handhold sets a hotbar block to latch onto in the air. */
class PocketHandholdTest {
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillArchitect.class));
    bench.player.inventory().setItem(0, new FakeItem(STONE, 4));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingInTheAirSetsAHandholdThatLatchesAndComesBack() {
    learn(1);
    assertThat(bench.handler("agility", "architect", AbilitySlot.SECOND, PocketHandhold.class)).isNotNull();
    AgilityParents.sprintJump(bench);

    sneak();

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).type()).isEqualTo(STONE);
    assertThat(AgilityMoves.latched(bench.player)).isTrue();
    assertThat(bench.count(STONE)).isEqualTo(3);
    bench.advance(101);
    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isTrue();
    assertThat(bench.count(STONE)).isEqualTo(4);
  }

  @Test
  void aWallInReachNeedsNoHandhold() {
    learn(3);
    bench.world.set(1, SignatureBench.Y, 0, "dirt");
    AgilityParents.sprintJump(bench);

    sneak();

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isTrue();
    assertThat(bench.count(STONE)).isEqualTo(4);
  }

  private void sneak() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void learn(int level) {
    bench.ability("agility", "architect", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
