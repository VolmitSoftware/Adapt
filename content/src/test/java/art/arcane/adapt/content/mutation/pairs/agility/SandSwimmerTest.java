package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Excavation, first ability: Sand Swimmer digs through soft ground on a slide. */
class SandSwimmerTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlideIntoSandDigsAheadIntoTheInventory() {
    learn(1);
    bench.player.inventory().setItem(1, FakeItem.tool("iron_shovel", 250));
    bench.world.set(0, SignatureBench.Y, 1, "sand");
    bench.world.set(0, SignatureBench.Y + 1, 1, "sand");

    AgilityParents.slide(bench);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 1).isAir()).isTrue();
    assertThat(bench.count(Id.minecraft("sand"))).isEqualTo(2);
    assertThat(bench.player.inventory().item(1).damage()).isEqualTo(2);
  }

  @Test
  void aSlideWithoutAShovelLeavesTheSand() {
    learn(3);
    bench.world.set(0, SignatureBench.Y, 1, "sand");

    AgilityParents.slide(bench);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).type()).isEqualTo(Id.minecraft("sand"));
  }

  private void learn(int level) {
    bench.ability("agility", "excavation", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
