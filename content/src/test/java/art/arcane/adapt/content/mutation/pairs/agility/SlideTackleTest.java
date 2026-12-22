package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Blocking, third ability: Slide Tackle bashes the creature a shield slide hits and throws the cone ahead. */
class SlideTackleTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShieldSlideFromAStandingStartBashesForTheBase() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(0.1D));
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
    assertThat(flat(zombie)).isCloseTo(3D / 2.2D, within(1.0E-6D));
    assertThat(zombie.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void theDamageScalesWithRunProgress() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityParents.topSpeed(bench);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.damageTaken()).isEqualTo(10D);
    assertThat(bench.handler("agility", "blocking", AbilitySlot.THIRD, SlideTackle.class).damage(0.5D))
        .isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void theThrowGrowsWithLevel() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(flat(zombie)).isCloseTo(5D / 2.2D, within(1.0E-6D));
  }

  @Test
  void theConePushesSeveralCreatures() {
    learn(2);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityMob left = AgilityMob.at(bench, "zombie", 1.5D, 2.5D);
    AgilityMob right = AgilityMob.at(bench, "zombie", -0.5D, 2.5D);
    AgilityMob behind = AgilityMob.at(bench, "zombie", 0.5D, -1.5D);

    AgilityParents.slide(bench);

    assertThat(first.damageTaken()).isCloseTo(4D, within(0.1D));
    assertThat(left.damageTaken()).isZero();
    assertThat(left.velocity().z()).isGreaterThan(0D);
    assertThat(right.velocity().z()).isGreaterThan(0D);
    assertThat(left.effect(SLOWNESS)).isNotNull();
    assertThat(flat(behind)).isZero();
  }

  @Test
  void playersInTheConeGetNoSlowness() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 1.5D, SignatureBench.Y, 2.5D)));
    bench.platform.host().track(rival);

    AgilityParents.slide(bench);

    assertThat(rival.velocity().z()).isGreaterThan(0D);
    assertThat(rival.effect(SLOWNESS)).isNull();
  }

  @Test
  void theCooldownHoldsTheNextSlide() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityParents.slide(bench);
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.advance(40);

    AgilityParents.slide(bench);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(0.1D));
  }

  @Test
  void aSlideWithoutAShieldBashesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.slide(bench);

    assertThat(zombie.damageTaken()).isZero();
  }

  private static double flat(AgilityMob mob) {
    return mob.velocity().withY(0D).length();
  }

  private void learn(int level) {
    bench.ability("agility", "blocking", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
