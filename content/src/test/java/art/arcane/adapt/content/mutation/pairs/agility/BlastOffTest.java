package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Nether, third ability: Blast Off turns a ground high jump into a fire blast. */
class BlastOffTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theBlastDamagesThrowsAndIgnitesNearbyCreaturesButNotTheJumper() {
    learn(1);
    AgilityMob piglin = AgilityMob.at(bench, "piglin", 2.5D, 0.5D);
    double ownHealth = bench.player.health();

    highJump();

    assertThat(piglin.health()).isCloseTo(16D, within(1.0E-9D));
    assertThat(piglin.fireTicks()).isPositive();
    assertThat(piglin.velocity().x()).isPositive();
    assertThat(piglin.velocity().y()).isPositive();
    assertThat(bench.player.health()).isEqualTo(ownHealth);
  }

  @Test
  void theTopLevelReachesFurtherAndHitsHarder() {
    learn(1);
    AgilityMob far = AgilityMob.at(bench, "hoglin", 4.5D, 0.5D);
    highJump();
    assertThat(far.health()).isEqualTo(20D);

    bench.close();
    bench = new SignatureBench(data.resolve("top"), List.of(SkillAgility.class, SkillNether.class));
    learn(3);
    AgilityMob again = AgilityMob.at(bench, "hoglin", 4.5D, 0.5D);
    highJump();
    assertThat(again.health()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void theBlastBreaksNoBlocks() {
    learn(3);
    AgilityMob.at(bench, "piglin", 2.5D, 0.5D);
    List<Id> before = blocks();

    highJump();

    assertThat(blocks()).isEqualTo(before);
  }

  @Test
  void theCooldownStopsASecondBlastAndDropsTheHigherJump() {
    learn(1);
    AgilityMob piglin = AgilityMob.at(bench, "piglin", 2.5D, 0.5D);
    bench.player.setOnGround(true);
    assertThat(AgilitySuperJump.scaledHeight(bench.player, 1D)).isCloseTo(1.5D, within(1.0E-9D));

    highJump();
    highJump();

    assertThat(piglin.health()).isCloseTo(16D, within(1.0E-9D));
    assertThat(AgilitySuperJump.scaledHeight(bench.player, 1D)).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void aPlainJumpDoesNotBlast() {
    learn(3);
    AgilityMob piglin = AgilityMob.at(bench, "piglin", 2.5D, 0.5D);
    bench.player.setOnGround(true);
    bench.player.setSneaking(false);

    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));

    assertThat(piglin.health()).isEqualTo(20D);
  }

  private List<Id> blocks() {
    List<Id> types = new ArrayList<>();
    for (int x = -5; x <= 5; x++) {
      for (int y = SignatureBench.Y - 2; y <= SignatureBench.Y + 2; y++) {
        for (int z = -5; z <= 5; z++) {
          types.add(bench.world.blockAt(x, y, z).type());
        }
      }
    }
    return types;
  }

  /** Skyrunner's charged jump off the ground: hold sneak and jump. */
  private void highJump() {
    bench.player.setOnGround(true);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
  }

  private void learn(int level) {
    bench.ability("agility", "nether", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
