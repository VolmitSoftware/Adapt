package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Brewing, first ability: Arrival Splash breaks your off-hand potion over a pearl landing. */
class ArrivalSplashTest {
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBrewing.class));
    bench.platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().potion(Id.minecraft("healing"), EffectInstance.of(INSTANT_HEALTH, 1, 0));
    bench.platform.host().potion(Id.minecraft("slowness"), EffectInstance.of(SLOWNESS, 400, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHealingPotionBreaksOverYouOnAPearlLanding() {
    bench.ability("rift", "brewing", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "brewing", AbilitySlot.FIRST, ArrivalSplash.class)).isNotNull();
    offHand("healing", 2);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.effect(INSTANT_HEALTH)).isNotNull();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void slownessLandsOnTheMobBesideYouAndNotOnYouWithinTheTopRadius() {
    bench.ability("rift", "brewing", AbilitySlot.FIRST, 3);
    offHand("slowness", 1);
    FakeLiving beside = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 3.5D);
    FakeLiving beyond = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 6D);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(beside.effect(SLOWNESS)).isNotNull();
    assertThat(beyond.effect(SLOWNESS)).isNull();
    assertThat(bench.player.effect(SLOWNESS)).isNull();
  }

  @Test
  void aHarmfulPotionWithNoMobAroundOrABlinkKeepsThePotion() {
    bench.ability("rift", "brewing", AbilitySlot.FIRST, 3);
    offHand("slowness", 1);
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);

    offHand("healing", 1);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench).add(-10D, 0D, 0D));
    assertThat(bench.player.effect(INSTANT_HEALTH)).isNull();
  }

  private void offHand(String potion, int amount) {
    FakeItem bottle = FakeItem.of("potion");
    bottle.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    bottle.setAmount(amount);
    bench.player.inventory().setOffHand(bottle);
  }
}
