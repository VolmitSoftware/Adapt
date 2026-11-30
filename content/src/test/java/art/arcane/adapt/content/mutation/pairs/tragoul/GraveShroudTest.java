package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Stealth, third ability: Grave Shroud leaves a hiding cloud where Corpse Explosion bursts. */
class GraveShroudTest {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void standingInTheCloudHidesYouAndItThinsOutAfterOneSecond() {
    bench.ability("tragoul", "stealth", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "stealth", AbilitySlot.THIRD, GraveShroud.class)).isNotNull();
    bench.upgrade("tragoul", PlagueNova.class, 1);

    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.hasEffect(INVISIBILITY)).isTrue();
    bench.advance(11);
    bench.player.removeEffect(INVISIBILITY);
    bench.advance(30);
    assertThat(bench.player.hasEffect(INVISIBILITY)).isFalse();
  }

  @Test
  void theTopLevelCloudStillHidesYouAfterTwoSeconds() {
    bench.ability("tragoul", "stealth", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", PlagueNova.class, 1);

    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));
    bench.player.removeEffect(INVISIBILITY);
    bench.advance(41);

    assertThat(bench.player.hasEffect(INVISIBILITY)).isTrue();
  }

  @Test
  void aCloudFarAwayDoesNotHideYou() {
    bench.ability("tragoul", "stealth", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", PlagueNova.class, 1);

    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 9.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.hasEffect(INVISIBILITY)).isFalse();
  }

  @Test
  void withoutCorpseExplosionNoCloudRises() {
    bench.ability("tragoul", "stealth", AbilitySlot.THIRD, 3);

    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.hasEffect(INVISIBILITY)).isFalse();
  }
}
