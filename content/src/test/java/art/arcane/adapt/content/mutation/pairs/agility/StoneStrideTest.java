package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.AttributeMod;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Discovery, second ability: Stone Stride adds armor to Armor-Up among hard blocks. */
class StoneStrideTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private StoneStride stride;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingThroughAStoneCorridorAddsFullArmor() {
    learn(1);
    corridor();

    sprint();

    assertThat(added()).isEqualTo(2D);
  }

  @Test
  void theTopLevelAddsMore() {
    learn(3);
    corridor();

    sprint();

    assertThat(added()).isEqualTo(4D);
  }

  @Test
  void anOpenFieldAddsNothing() {
    learn(3);

    sprint();

    assertThat(added()).isZero();
  }

  private void sprint() {
    bench.player.setSprinting(true);
    AgilityParents.move(bench);
  }

  private void corridor() {
    for (int x = -1; x <= 1; x++) {
      for (int y = -1; y <= 2; y++) {
        for (int z = -1; z <= 1; z++) {
          if (x != 0 || z != 0 || y < 0 || y > 1) {
            bench.world.set(x, SignatureBench.Y + y, z, "stone");
          }
        }
      }
    }
  }

  private double added() {
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(stride.getId().toString(), "stone-stride"));
    return mod == null ? 0D : mod.amount();
  }

  private void learn(int level) {
    bench.ability("agility", "discovery", AbilitySlot.SECOND, level);
    stride = bench.handler("agility", "discovery", AbilitySlot.SECOND, StoneStride.class);
  }
}
