package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Swords, third ability: Silent Lunge veils a lunge started from a sneak. */
class SilentLungeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintStrikeRightOutOfASneakVeilsYou() {
    bench.ability("stealth", "swords", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "swords", AbilitySlot.THIRD, SilentLunge.class)).isNotNull();
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_sword")));
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false);

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void aSprintStrikeWithoutASneakIsOrdinary() {
    bench.ability("stealth", "swords", AbilitySlot.THIRD, 3);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_sword")));
    bench.player.setSprinting(true);

    bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false);

    assertThat(PairTests.veiled(bench)).isFalse();
  }
}
