package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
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

/** Ranged leading Discovery, second ability: Weak Spot arrows ignore part of the armor of a creature you looked over. */
class WeakSpotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillDiscovery.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    zombie.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowOnALookedOverTargetIgnoresPartOfItsArmor() {
    bench.ability("ranged", "discovery", AbilitySlot.SECOND, 1);
    look();

    double damage = archery.hit(archery.loose(), zombie, 10D).damage();

    assertThat(damage).isCloseTo(10D * WeakSpot.kept(10D, 8D, 0D) / WeakSpot.kept(10D, 10D, 0D), within(1.0E-9D));
  }

  @Test
  void theTopLevelIgnoresHalf() {
    bench.ability("ranged", "discovery", AbilitySlot.SECOND, 3);
    look();

    double damage = archery.hit(archery.loose(), zombie, 10D).damage();

    assertThat(damage).isCloseTo(10D * WeakSpot.kept(10D, 5D, 0D) / WeakSpot.kept(10D, 10D, 0D), within(1.0E-9D));
  }

  @Test
  void aTargetNotLookedOverTakesTheUsualHit() {
    bench.ability("ranged", "discovery", AbilitySlot.SECOND, 3);

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void aLookOnABlockWhoseUseIsDeniedStillMarksTheTarget() {
    bench.ability("ranged", "discovery", AbilitySlot.SECOND, 3);
    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    double damage = archery.hit(archery.loose(), zombie, 10D).damage();

    assertThat(damage).isCloseTo(10D * WeakSpot.kept(10D, 5D, 0D) / WeakSpot.kept(10D, 10D, 0D), within(1.0E-9D));
  }

  @Test
  void aLookWhoseItemUseIsDeniedMarksNothing() {
    bench.ability("ranged", "discovery", AbilitySlot.SECOND, 3);
    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }

  private void look() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
