package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** TragOul leading Stealth, first ability: False Corpse leaves a decoy for the hunters on a save. */
class FalseCorpseTest {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final Id ARMOR_STAND = Id.minecraft("armor_stand");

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
  void aSaveTurnsTheHuntersOntoADecoyAndHidesYouUntilYouStrike() {
    bench.ability("tragoul", "stealth", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "stealth", AbilitySlot.FIRST, FalseCorpse.class)).isNotNull();
    bench.upgrade("tragoul", Deathless.class, 1);
    RitesTestKit.Hunter hunter = RitesTestKit.hunter(bench, 3.5D, 0.5D);

    RitesTestKit.lethal(bench);

    assertThat(hunter.target()).isNotNull();
    assertThat(hunter.target().type()).isEqualTo(ARMOR_STAND);
    assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isGreaterThan(200);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.kit.hit(bench.player, zombie, 2D, false);
    assertThat(bench.player.hasEffect(INVISIBILITY)).isFalse();
  }

  @Test
  void aLaterPotionSurvivesTheFirstStrikeAfterTheCap() {
    bench.ability("tragoul", "stealth", AbilitySlot.FIRST, 1);
    FalseCorpse corpse = bench.handler("tragoul", "stealth", AbilitySlot.FIRST, FalseCorpse.class);
    bench.upgrade("tragoul", Deathless.class, 1);
    RitesTestKit.hunter(bench, 3.5D, 0.5D);
    RitesTestKit.lethal(bench);

    bench.advance(corpse.getConfig().invisibleCapTicks + 1);
    bench.player.addEffect(EffectInstance.of(INVISIBILITY, 9600, 0));
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.hasEffect(INVISIBILITY)).isTrue();
  }

  @Test
  void withoutASaveNoDecoyFalls() {
    bench.ability("tragoul", "stealth", AbilitySlot.FIRST, 3);
    RitesTestKit.Hunter hunter = RitesTestKit.hunter(bench, 3.5D, 0.5D);

    RitesTestKit.lethal(bench);

    assertThat(hunter.target()).isEqualTo(bench.player);
  }
}
