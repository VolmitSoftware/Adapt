package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Pickaxe, third ability: Petrified Escape hardens you after a Void Skin save. */
class PetrifiedEscapeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id RESISTANCE = Id.minecraft("resistance");

  @Test
  void aMiningBlinkGivesTheShortGuard() {
    bench.ability("rift", "pickaxe", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    RiftArrivalMoves.blink(bench, bench.player.location().add(5D, 0D, 0D));
    assertThat(bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
    assertThat(bench.player.effect(RESISTANCE).durationTicks()).isBetween(54, 60);
  }

  @Test
  void aSaveGrantsTwoStacksAtTheFirstLevel() {
    bench.ability("rift", "pickaxe", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "pickaxe", AbilitySlot.THIRD, PetrifiedEscape.class)).isNotNull();

    VoidSaveBench.save(bench);

    EffectInstance resistance = bench.player.effect(RESISTANCE);
    assertThat(resistance).isNotNull();
    assertThat(resistance.amplifier()).isEqualTo(1);
    assertThat(resistance.durationTicks()).isEqualTo(200);
  }

  @Test
  void theTopLevelGrantsFourStacks() {
    bench.ability("rift", "pickaxe", AbilitySlot.THIRD, 3);

    VoidSaveBench.save(bench);

    assertThat(bench.player.effect(RESISTANCE).amplifier()).isEqualTo(3);
  }

  @Test
  void theGuardKeepsItsIconOnceTheSaveHasFinished() {
    bench.ability("rift", "pickaxe", AbilitySlot.THIRD, 3);
    VoidSaveBench.save(bench);

    bench.adapt.awaitTicks(() -> !RiftSaveReactions.escaping(bench.player), 5000L);

    assertThat(bench.player.effect(RESISTANCE).icon()).isTrue();
  }

  @Test
  void aPlainBlinkGrantsNothing() {
    bench.ability("rift", "pickaxe", AbilitySlot.THIRD, 3);
    VoidSaveBench.ready(bench);

    VoidSaveBench.blink(bench, bench.player.location(), bench.player.location().add(5D, 0D, 0D));

    assertThat(bench.player.effect(RESISTANCE)).isNull();
  }

  @Test
  void aSaveWithoutTheAbilityGrantsNothing() {
    bench.kit.mutate("rift", "pickaxe");

    VoidSaveBench.save(bench);

    assertThat(bench.player.effect(RESISTANCE)).isNull();
  }
}
