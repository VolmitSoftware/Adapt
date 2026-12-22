package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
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

/** Ranged leading Stealth, third ability: Spotted Pin pins a mob that just spotted you. */
class SpottedPinTest {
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
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void pinningTheSpotterHidesTheArcher() {
    bench.ability("ranged", "stealth", AbilitySlot.THIRD, 3);
    spot();
    archery.hit(archery.loose(), zombie, 2D);
    assertThat(bench.player.effect(Id.minecraft("invisibility")).durationTicks()).isEqualTo(80);
  }

  @Test
  void theNextArrowAtAMobThatSpottedYouPinsIt() {
    bench.ability("ranged", "stealth", AbilitySlot.THIRD, 1);
    spot();

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, pinKey())).isNotNull();
  }

  @Test
  void theWindowCloses() {
    bench.ability("ranged", "stealth", AbilitySlot.THIRD, 1);
    spot();
    bench.advance(50);

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, pinKey())).isNull();
  }

  @Test
  void aMobThatNeverSpottedYouIsNotPinned() {
    bench.ability("ranged", "stealth", AbilitySlot.THIRD, 3);

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, pinKey())).isNull();
  }

  private void spot() {
    bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  private Id pinKey() {
    SpottedPin pin = bench.handler("ranged", "stealth", AbilitySlot.THIRD, SpottedPin.class);
    return AdaptAttributeService.get().modifierKey(pin.getId().toString(), "pin");
  }
}
