package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Brewing, second ability: Wild Pantry rolls brewing ingredients through Herbalist's Luck. */
class WildPantryTest {
  private static final Id SPIDER_EYE = Id.minecraft("spider_eye");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void grassBrokenWithHerbalistsLuckSometimesDropsSpiderEyes() {
    bench.ability("herbalism", "brewing", AbilitySlot.SECOND, 3);
    assertThat(bench.handler("herbalism", "brewing", AbilitySlot.SECOND, WildPantry.class)).isNotNull();
    learnLuck(3);

    breakMany("short_grass", 200);

    assertThat(bench.count(SPIDER_EYE)).isBetween(1, 199);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void withoutHerbalistsLuckNothingExtraDrops() {
    bench.ability("herbalism", "brewing", AbilitySlot.SECOND, 3);

    breakMany("short_grass", 100);

    assertThat(bench.count(SPIDER_EYE)).isZero();
  }

  @Test
  void otherBlocksRollNothing() {
    bench.ability("herbalism", "brewing", AbilitySlot.SECOND, 3);
    learnLuck(3);

    breakMany("dirt", 100);

    assertThat(bench.count(SPIDER_EYE)).isZero();
    assertThat(bench.count(Id.minecraft("glistering_melon_slice"))).isZero();
  }

  private void learnLuck(int level) {
    bench.upgrade("herbalism", HarvestMoon.class, level);
  }

  private void breakMany(String type, int times) {
    BlockRef block = bench.world.blockAt(2, SignatureBench.Y, 0);
    for (int i = 0; i < times; i++) {
      bench.adapt.post(new BlockDropItemEvent(bench.player, block, FakeBlockState.of(type), List.of()));
    }
  }
}
