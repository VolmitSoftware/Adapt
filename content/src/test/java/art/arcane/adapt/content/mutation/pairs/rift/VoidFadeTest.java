package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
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

/** Rift leading Stealth, third ability: Void Fade hides you after a save. */
class VoidFadeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @Test
  void aSaveLandsYouInvisibleAndUntargeted() {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "stealth", AbilitySlot.THIRD, VoidFade.class)).isNotNull();
    VoidSaveBench.save(bench);

    assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(40);
    assertThat(target(zombie()).isCancelled()).isTrue();
  }

  @Test
  void theTopLevelHidesYouLonger() {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 3);

    VoidSaveBench.save(bench);

    assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(80);
  }

  @Test
  void strikingEndsTheFade() {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 3);
    VoidSaveBench.save(bench);
    FakeLiving zombie = zombie();

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bench.player.effect(INVISIBILITY)).isNull();
    assertThat(target(zombie).isCancelled()).isFalse();
  }

  @Test
  void withoutASaveMobsStillTargetYou() {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 3);

    assertThat(target(zombie()).isCancelled()).isFalse();
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 3D, SignatureBench.Y, 0D);
  }

  private EntityTargetEvent target(FakeLiving zombie) {
    return bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
