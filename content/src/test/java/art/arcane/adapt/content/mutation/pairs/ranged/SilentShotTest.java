package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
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
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Stealth, first ability: Silent Shot hits harder from hiding and gives nothing away. */
class SilentShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillStealth.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 600, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHiddenArrowHitsWithPartOfTheMultiplierAndTheTargetStaysQuiet() {
    bench.ability("ranged", "stealth", AbilitySlot.FIRST, 1);
    FakeLiving neighbour = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 8.5D);

    double damage = archery.hit(archery.loose(), zombie, 10D).damage();
    bench.player.removeEffect(Id.minecraft("invisibility"));

    assertThat(damage).isCloseTo(14D, within(1.0E-9D));
    assertThat(target(zombie).isCancelled()).isTrue();
    assertThat(target(neighbour).isCancelled()).isTrue();
  }

  @Test
  void theQuietEnds() {
    bench.ability("ranged", "stealth", AbilitySlot.FIRST, 3);
    archery.hit(archery.loose(), zombie, 10D);
    bench.player.removeEffect(Id.minecraft("invisibility"));
    bench.advance(70);

    assertThat(target(zombie).isCancelled()).isFalse();
  }

  @Test
  void aSeenArcherHitsAsUsual() {
    bench.ability("ranged", "stealth", AbilitySlot.FIRST, 3);
    bench.player.removeEffect(Id.minecraft("invisibility"));

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
    assertThat(target(zombie).isCancelled()).isFalse();
  }

  private EntityTargetEvent target(FakeLiving mob) {
    return bench.adapt.post(new EntityTargetEvent(mob, bench.player, EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY));
  }
}
