package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Nether, third ability: Lava Lunge carries a lunge across lava. */
class LavaLungeTest {
  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillNether.class));
    swords.floor(8);
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 1.5D);
    swords.bench.player.setSprinting(true);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aLungeOverThreeBlocksOfLavaStridesAcross() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    assertThat(swords.bench.handler("swords", "nether", AbilitySlot.THIRD, LavaLunge.class)).isNotNull();
    lava(3);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(swords.bench.player.velocity().z()).isPositive();
    assertThat(swords.bench.player.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void aStrideThatFallsShortIsSetDownOnTheFarBank() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    lava(3);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.player.teleport(swords.bench.player.location().add(0D, 0D, 2D), null);
    swords.bench.advance(30);

    assertThat(swords.bench.player.location().z()).isEqualTo(4.5D);
  }

  @Test
  void theTopLevelCrossesFiveBlocks() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 3);
    lava(5);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(swords.bench.player.velocity().z()).isPositive();
  }

  @Test
  void lavaWiderThanTheLevelIsNotCrossed() {
    swords.bench.ability("swords", "nether", AbilitySlot.THIRD, 1);
    lava(4);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.advance(1);

    assertThat(swords.bench.player.hasEffect(Id.minecraft("fire_resistance"))).isFalse();
  }

  private void lava(int width) {
    for (int z = 1; z <= width; z++) {
      swords.bench.world.set(0, 60, z, "lava");
    }
  }
}
