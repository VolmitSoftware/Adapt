package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Rift, first ability: Seeker's Eye sends an ender eye toward a chosen structure kind. */
class SeekersEyeTest {
  private static final Id EYE = Id.minecraft("ender_eye");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Loc treasure;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRift.class));
    treasure = new Loc(bench.world, 300D, 60D, 0D);
    bench.world.nearestStructure(DiscoveryStructures.SENSED.get(0), treasure);
    bench.player.holding(new FakeItem(EYE, 3));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChosenKindIsFoundAndTheEyeUsedUp() {
    bench.ability("discovery", "rift", AbilitySlot.FIRST, 1);

    choose();
    click(InteractAction.RIGHT_CLICK_AIR, false);

    assertThat(bench.player.compassTarget()).isEqualTo(treasure);
    assertThat(bench.count(EYE)).isEqualTo(2);
  }

  @Test
  void aStructurePastTheReachIsNotFound() {
    bench.ability("discovery", "rift", AbilitySlot.FIRST, 1);
    SeekersEye eye = bench.handler("discovery", "rift", AbilitySlot.FIRST, SeekersEye.class);
    bench.world.nearestStructure(DiscoveryStructures.SENSED.get(0), new Loc(bench.world, eye.reach(1) + 100D, 60D, 0D));

    choose();
    click(InteractAction.RIGHT_CLICK_AIR, false);

    assertThat(bench.player.compassTarget()).isNull();
    assertThat(bench.count(EYE)).isEqualTo(3);
  }

  @Test
  void theTopLevelSearchesFarther() {
    bench.ability("discovery", "rift", AbilitySlot.FIRST, 3);
    SeekersEye eye = bench.handler("discovery", "rift", AbilitySlot.FIRST, SeekersEye.class);

    assertThat(eye.reach(3)).isGreaterThan(eye.reach(1));
  }

  @Test
  void withoutAChosenKindTheEyeIsLeftToTheGame() {
    bench.ability("discovery", "rift", AbilitySlot.FIRST, 3);

    click(InteractAction.RIGHT_CLICK_AIR, false);

    assertThat(bench.count(EYE)).isEqualTo(3);
    assertThat(bench.player.compassTarget()).isNull();
  }

  private void choose() {
    click(InteractAction.LEFT_CLICK_AIR, true);
  }

  private void click(InteractAction action, boolean sneaking) {
    bench.player.setSneaking(sneaking);
    bench.adapt.post(new PlayerInteractEvent(bench.player, action, Hand.MAIN_HAND, bench.player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  @Test
  void theEyeFliesItsFlightThenHangsAtTheEndForItsHangTime() {
    bench.ability("discovery", "rift", AbilitySlot.FIRST, 1);
    SeekersEye seeker = bench.handler("discovery", "rift", AbilitySlot.FIRST, SeekersEye.class);
    List<AdaptEffectEvent> hangs = DiscoveryBench.cues(bench, "seeker_hang");
    int flight = SeekersEye.flightTicks(Math.sqrt(12D * 12D + 4D), 0.8D);

    choose();
    click(InteractAction.RIGHT_CLICK_AIR, false);
    bench.advance(flight - 1);
    int early = hangs.size();
    bench.advance(2);

    assertThat(early).isZero();
    assertThat(hangs).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.args().integer("ticks", 0)).isEqualTo(seeker.getConfig().eyeHangTicks);
      assertThat(event.args().id("item", null)).isEqualTo(EYE);
    });
    assertThat(SeekersEye.flightTicks(12D, 0.8D)).isEqualTo(15);
  }
}
