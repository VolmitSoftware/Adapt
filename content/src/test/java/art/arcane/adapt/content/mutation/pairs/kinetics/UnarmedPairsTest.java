package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Unarmed: Titan Grip, Small Fists and Air Catch. */
class UnarmedPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "unarmed", SkillUnarmed.class);
    k.bench.player.holding(FakeItem.empty());
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void titanGripThrowsAGrappledMobFarther() {
    k.learn(AbilitySlot.FIRST, 1, TitanGrip.class);
    k.bench.upgrade("unarmed", SeismicThrow.class, 1);
    k.bench.player.setAttributeBase(Attributes.SCALE, 1.5D);
    FakeLiving zombie = hurl();

    assertThat(zombie.velocity().z()).isCloseTo(1.25D, within(1.0E-9D));
  }

  @Test
  void titanGripNeedsTitanForm() {
    k.learn(AbilitySlot.FIRST, 1, TitanGrip.class);
    k.bench.upgrade("unarmed", SeismicThrow.class, 1);
    FakeLiving zombie = hurl();

    assertThat(zombie.velocity().z()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void smallFistsKeepsTheComboPastItsWindowInPocketForm() throws InterruptedException {
    k.learn(AbilitySlot.SECOND, 1, SmallFists.class);
    UnbrokenCombo combo = k.bench.upgrade("unarmed", UnbrokenCombo.class, 1);
    k.bench.player.setAttributeBase(Attributes.SCALE, 0.5D);

    assertThat(punchTwice(combo)).isEqualTo(2);
  }

  @Test
  void smallFistsLetsTheComboLapseInNormalForm() throws InterruptedException {
    k.learn(AbilitySlot.SECOND, 1, SmallFists.class);
    UnbrokenCombo combo = k.bench.upgrade("unarmed", UnbrokenCombo.class, 1);

    assertThat(punchTwice(combo)).isEqualTo(1);
  }

  @Test
  void airCatchPullsAThrownMobToYou() {
    k.learn(AbilitySlot.THIRD, 1, AirCatch.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.bench.upgrade("unarmed", SeismicThrow.class, 1);
    FakeLiving zombie = k.zombie(0.5D, 3D);
    k.holdMace();
    k.smash(zombie, 4F);
    k.bench.player.holding(FakeItem.empty());

    swing();

    assertThat(zombie.velocity().z()).isLessThan(0D);
  }

  @Test
  void airCatchNeedsAWindburstFirst() {
    k.learn(AbilitySlot.THIRD, 1, AirCatch.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.bench.upgrade("unarmed", SeismicThrow.class, 1);
    FakeLiving zombie = k.zombie(0.5D, 3D);

    swing();

    assertThat(zombie.velocity().z()).isZero();
  }

  private FakeLiving hurl() {
    FakeLiving zombie = k.zombie(0.5D, 1.5D);
    k.bench.player.setSneaking(true);
    k.bench.kit.hit(k.bench.player, zombie, 1D, false);
    k.bench.kit.hit(k.bench.player, zombie, 1D, false);
    k.bench.advance(1);
    zombie.setVelocity(new Vec3(0D, 0.3D, 1D));
    k.bench.advance(3);
    return zombie;
  }

  private int punchTwice(UnbrokenCombo combo) throws InterruptedException {
    FakeLiving zombie = k.zombie(0.5D, 1.5D);
    long window = combo.getComboWindowMillis(1);
    k.bench.kit.hit(k.bench.player, zombie, 1D, false);
    Thread.sleep(window + 150L);
    k.bench.kit.hit(k.bench.player, zombie, 1D, false);
    return combo.combo.stacks(k.bench.player, window, System.currentTimeMillis());
  }

  private void swing() {
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
