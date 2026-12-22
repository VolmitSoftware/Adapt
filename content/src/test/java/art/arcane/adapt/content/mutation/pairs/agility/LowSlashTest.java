package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Swords, second ability: Low Slash slows creatures a sword slide passes. */
class LowSlashTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwordSlideSlowsTheCreatureItPasses() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void aSlideWithoutASwordCutsNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aRisingSwingCritsWithoutDoublingAnExistingCriticalAndOnlyThreeCanHang() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob mob = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    for (int i = 0; i < 4; i++) {
      bench.player.setOnGround(false);
      bench.player.setVelocity(new Vec3(0.2D, 0.4D, 0D));
      assertThat(bench.kit.hit(bench.player, mob, 4D, i == 1).damage()).isEqualTo(i == 1 ? 4D : 6D);
      assertThat(bench.player.velocity().y()).isEqualTo(i < 3 ? 0D : 0.4D);
    }
  }

  @Test
  void sprintingIntoAPlayerDoesNotAlsoGrantACritical() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_sword"));
    bench.player.setOnGround(false);
    bench.player.setSprinting(true);
    FakePlayer rival = bench.platform.player("Rival", 0D, SignatureBench.Y, 2D);
    assertThat(bench.kit.hit(bench.player, rival, 4D, false).damage()).isEqualTo(4D);
  }

  private void learn(int level) {
    bench.ability("agility", "swords", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
