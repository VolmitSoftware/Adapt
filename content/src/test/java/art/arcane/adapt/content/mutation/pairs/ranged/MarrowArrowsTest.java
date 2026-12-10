package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Trag'Oul, first ability: Marrow Arrows fires bones that drain health. */
class MarrowArrowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillTragOul.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("bone"), 3));
    bench.player.setHealth(10D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anEmptyQuiverLoosesABoneThatDrainsOnHit() {
    bench.ability("ranged", "tragoul", AbilitySlot.FIRST, 1);

    click();

    assertThat(bench.player.launched()).hasSize(1);
    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(2);
    FakeProjectile bone = bench.player.launched().get(0);
    assertThat(bone.damage()).isCloseTo(1.4D, within(1.0E-9D));
    assertThat(archery.hit(bone, zombie, 3D).damage()).isCloseTo(3.5D, within(1.0E-9D));
    assertThat(bench.player.health()).isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void bonesWaitASecondBetweenShots() {
    bench.ability("ranged", "tragoul", AbilitySlot.FIRST, 3);

    click();
    click();
    bench.advance(21);
    click();

    assertThat(bench.player.launched()).hasSize(2);
  }

  @Test
  void withArrowsLeftNoBoneIsLoosed() {
    bench.ability("ranged", "tragoul", AbilitySlot.FIRST, 3);
    bench.player.inventory().addItem(new FakeItem(ArrowShots.ARROW, 1));

    click();

    assertThat(bench.player.launched()).isEmpty();
  }

  @Test
  void aClickOnABlockWhoseUseIsDeniedStillLoosesABone() {
    bench.ability("ranged", "tragoul", AbilitySlot.FIRST, 1);

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(bench.player.launched()).hasSize(1);
  }

  @Test
  void aClickWhoseItemUseIsDeniedLoosesNothing() {
    bench.ability("ranged", "tragoul", AbilitySlot.FIRST, 1);

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(bench.player.launched()).isEmpty();
  }

  private void click() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
