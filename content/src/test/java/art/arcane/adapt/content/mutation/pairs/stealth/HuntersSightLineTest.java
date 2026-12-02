package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Ranged, third ability: Hunter's Sight Line outlines the mobs you aim toward. */
class HuntersSightLineTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDrawnBowWhileSneakingMarksTheMobAhead() {
    bench.ability("stealth", "ranged", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "ranged", AbilitySlot.THIRD, HuntersSightLine.class)).isNotNull();
    StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    draw();

    tick();

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void withNoBowDrawnNothingIsMarked() {
    bench.ability("stealth", "ranged", AbilitySlot.THIRD, 3);
    StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    bench.player.setSneaking(true);

    tick();

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  private void tick() {
    bench.handler("stealth", "ranged", AbilitySlot.THIRD, HuntersSightLine.class).onTick();
    bench.advance(1);
  }

  private void draw() {
    bench.player.setSneaking(true);
    bench.player.setHandRaised(true);
    bench.player.setActiveItem(bench.platform.host().items().create(Id.minecraft("bow")));
  }
}
