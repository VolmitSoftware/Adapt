package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Ranged, first ability: Arrow Pitons hang you from your stuck arrows. */
class ArrowPitonsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingBesideYourStuckArrowHangsYouThenJumpsYouOff() {
    learn(1);
    FakeProjectile arrow = stuckArrow();
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));

    sneak(true);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    sneak(false);

    assertThat(bench.player.velocity().y()).isEqualTo(0.75D);
    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void withSkyrunnerAPitonInReachTakesTheSneakWithoutSpendingACharge() {
    learn(1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    stuckArrow();
    AgilityParents.sprintJump(bench);
    int charges = AgilityMoves.airCharges(bench.player);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));

    sneak(true);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(charges);
  }

  @Test
  void fromLevelTwoTheArrowComesBack() {
    learn(2);
    FakeProjectile arrow = stuckArrow();
    bench.player.setOnGround(false);

    sneak(true);

    assertThat(arrow.isValid()).isFalse();
    assertThat(bench.count(Id.minecraft("arrow"))).isEqualTo(1);
  }

  @Test
  void anArrowThatCannotBePickedUpIsNotReturned() {
    learn(2);
    FakeProjectile arrow = stuckArrow();
    arrow.setPickupRule(ArrowPickup.CREATIVE_ONLY);
    bench.player.setOnGround(false);

    sneak(true);

    assertThat(bench.count(Id.minecraft("arrow"))).isZero();
  }

  private FakeProjectile stuckArrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location().add(1D, 1D, 0D)));
    arrow.setInBlock(true);
    arrow.setShooter(bench.player);
    return arrow;
  }

  private void sneak(boolean sneaking) {
    bench.player.setSneaking(sneaking);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, sneaking));
  }

  private void learn(int level) {
    bench.ability("agility", "ranged", AbilitySlot.FIRST, level);
  }
}
