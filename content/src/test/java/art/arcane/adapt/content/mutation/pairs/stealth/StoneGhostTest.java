package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Discovery, third ability: Stone Ghost refills Ghost's Armor faster underground. */
class StoneGhostTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void underAStoneCeilingASecondLayerBuilds() {
    bench.ability("stealth", "discovery", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "discovery", AbilitySlot.THIRD, StoneGhost.class)).isNotNull();
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    bench.world.set(0, SignatureBench.Y + 2, 0, "stone");
    double before = bench.player.attributeValue(Attributes.ARMOR);
    PairTests.meld(bench);

    PairTests.move(bench, 0D);

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isGreaterThan(before);
  }

  @Test
  void underOpenSkyNothingMoreBuilds() {
    bench.ability("stealth", "discovery", AbilitySlot.THIRD, 3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    double before = bench.player.attributeValue(Attributes.ARMOR);
    PairTests.meld(bench);

    PairTests.move(bench, 0D);

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }
}
