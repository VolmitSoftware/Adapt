package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QuickenedEdgeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private QuickenedEdge edge;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillChronos.class));
    edge = (QuickenedEdge) bench.ability("enchanting", "chronos", AbilitySlot.THIRD, 3).getSignature();
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void cursesCannotSpeedUpAWeapon() {
    FakeItem sword = FakeItem.tool("iron_sword", 250).enchant("sharpness", 3).enchant("vanishing_curse", 1);
    assertThat(QuickenedEdge.enchantLevels(sword)).isEqualTo(3);
    assertThat(edge.cut(sword, 3, false)).isEqualTo(0.09D);
  }

  @Test
  void aFullyEnchantedWeaponRespectsBothCaps() {
    FakeItem sword = FakeItem.tool("diamond_sword", 1500).enchant("sharpness", 5).enchant("looting", 3)
        .enchant("unbreaking", 3).enchant("sweeping_edge", 3);
    assertThat(edge.cut(sword, 1, false)).isEqualTo(0.2D);
    assertThat(edge.cut(sword, 3, false)).isEqualTo(0.4D);
    assertThat(edge.cut(sword, 3, true)).isEqualTo(0.15D);
  }

  @Test
  void switchingToARangedWeaponRemovesTheModifier() {
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));
    edge.refresh(bench.player, true, false);
    assertThat(edge.hasTickDemand()).isTrue();
    bench.player.holding(FakeItem.tool("bow", 120).enchant("power", 5));
    edge.refresh(bench.player, true, false);
    assertThat(edge.hasTickDemand()).isFalse();
  }
}
