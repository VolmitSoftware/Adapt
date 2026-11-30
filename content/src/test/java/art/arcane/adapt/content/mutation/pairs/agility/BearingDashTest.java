package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Discovery, first ability: Bearing Dash bends an air dash onto a nearby structure. */
class BearingDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashAimedNearAStructureBendsOntoItAndGoesFarther() {
    learn(1);
    assertThat(bench.handler("agility", "discovery", AbilitySlot.FIRST, BearingDash.class)).isNotNull();
    structureAt(3.5D, 24.5D);
    double plain = plainDash();
    learnAgain();

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    Vec3 thrown = bench.player.velocity().withY(0D);
    assertThat(thrown.length()).isCloseTo(plain * 1.2D, within(1.0E-6D));
    assertThat(thrown.x()).isGreaterThan(0D);
  }

  @Test
  void aDashAimedAwayFromTheStructureStaysStraight() {
    learn(3);
    structureAt(24.5D, 0.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.player.velocity().x()).isZero();
  }

  private double plainDash() {
    bench.kit.learn("agility", "discovery", AbilitySlot.FIRST, 0);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    double speed = bench.player.velocity().withY(0D).length();
    bench.player.setVelocity(Vec3.ZERO);
    return speed;
  }

  private void learnAgain() {
    bench.kit.learn("agility", "discovery", AbilitySlot.FIRST, 1);
  }

  private void structureAt(double x, double z) {
    Box bounds = new Box(x - 2D, SignatureBench.Y, z - 2D, x + 2D, SignatureBench.Y + 4D, z + 2D);
    bench.world.structuresAt(new ChunkPos((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4),
        List.of(new GeneratedStructure(Id.minecraft("village_plains"), Id.minecraft("jigsaw"), bounds)));
  }

  private void learn(int level) {
    bench.ability("agility", "discovery", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.learn(bench, "discovery", Omniscience.class, 1);
  }
}
