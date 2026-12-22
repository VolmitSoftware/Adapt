package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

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
  void crouchingTurnsPhaseStepIntoAnEscape() {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 3);
    bench.player.setSneaking(true);
    RiftArrivalMoves.blink(bench, bench.player.location().add(5D, 0D, 0D));
    assertThat(bench.player.effect(INVISIBILITY)).isNotNull();
    assertThat(target(zombie()).isCancelled()).isTrue();
  }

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

  @Test
  void aSaveMeldsYouWithoutABodyLookAndShowsYouTheTimeLeft() {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 1);
    try (RiftCueSpy cues = new RiftCueSpy();
         MockedStatic<HudStatus> hud = mockStatic(HudStatus.class, CALLS_REAL_METHODS)) {
      PlayerTeleportEvent save = VoidSaveBench.save(bench);

      assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(40);
      hud.verify(() -> HudStatus.duration(eq(bench.player.uuid()), any(Adaptation.class), anyLong(), eq(2000L)));
      assertThat(bench.player.heardSounds()).contains(Id.minecraft("block.wool.place"));
      assertThat(cues.named("void_fade")).singleElement().satisfies((RiftCueSpy.Sent sent) ->
          assertThat(sent.at().distance(save.to())).isLessThan(1.0E-6D));
    }
  }

  @Test
  void strikingWhileMeldedClosesAFoldAtTheStrikersFeet() {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 3);
    VoidSaveBench.save(bench);
    FakeLiving zombie = zombie();
    try (RiftCueSpy cues = new RiftCueSpy();
         MockedStatic<HudStatus> hud = mockStatic(HudStatus.class, CALLS_REAL_METHODS)) {
      bench.kit.hit(bench.player, zombie, 1D, false);

      assertThat(cues.named("void_fade_reveal")).singleElement().satisfies((RiftCueSpy.Sent sent) ->
          assertThat(sent.at().distance(bench.player.location())).isCloseTo(0D, within(1.0E-6D)));
      assertThat(cues.named("tear")).isEmpty();
      hud.verify(() -> HudStatus.clear(eq(bench.player.uuid()), any(Adaptation.class), eq(HudGlyph.DURATION)));
    }
  }

  @Test
  void strikingAfterTheMeldRanOutRevealsNothing() throws InterruptedException {
    bench.ability("rift", "stealth", AbilitySlot.THIRD, 1);
    bench.handler("rift", "stealth", AbilitySlot.THIRD, VoidFade.class).getConfig().fadeTicksByLevel = new int[]{1, 1, 1};
    VoidSaveBench.save(bench);
    Thread.sleep(120L);
    FakeLiving zombie = zombie();
    try (RiftCueSpy cues = new RiftCueSpy()) {
      bench.kit.hit(bench.player, zombie, 1D, false);

      assertThat(cues.named("void_fade_reveal")).isEmpty();
    }
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 3D, SignatureBench.Y, 0D);
  }

  private EntityTargetEvent target(FakeLiving zombie) {
    return bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
