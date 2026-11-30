package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillSwords;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Golemancy, first ability: Second Duel leaves golem-engaged mobs out of the duel count. */
class SecondDuelTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DuelMob mine;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobFightingYourGolemLeavesTheDuelStanding() {
    bench.ability("swords", "golemancy", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("swords", "golemancy", AbilitySlot.FIRST, SecondDuel.class)).isNotNull();
    crowd(6.5D);

    assertThat(bench.kit.hit(bench.player, mine, 10D, false).damage()).isCloseTo(12.5D, within(1.0E-6D));
  }

  @Test
  void theDefenceHalfComesOnlyAtTheTopLevel() {
    bench.ability("swords", "golemancy", AbilitySlot.FIRST, 1);
    crowd(6.5D);

    assertThat(DuelBenches.struck(bench, mine, 10D).damage()).isEqualTo(10D);

    bench.kit.learn("swords", "golemancy", AbilitySlot.FIRST, 3);
    assertThat(DuelBenches.struck(bench, mine, 10D).damage()).isCloseTo(8.3D, within(1.0E-6D));
  }

  @Test
  void aMobFarFromTheGolemStillBreaksTheDuel() {
    bench.ability("swords", "golemancy", AbilitySlot.FIRST, 1);
    crowd(10.5D);

    assertThat(bench.kit.hit(bench.player, mine, 10D, false).damage()).isEqualTo(10D);
  }

  private void crowd(double golemX) {
    DuelBenches.duelist(bench, 1);
    mine = DuelMob.monster(bench.world, 2.5D, 0.5D);
    DuelMob busy = DuelMob.monster(bench.world, 4.5D, 0.5D);
    busy.setTarget(DuelMob.ally(bench.world, bench.player.uuid(), true, golemX, 0.5D));
  }
}
