package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTaming;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Taming, third ability: Leap Frog leaps your mount high. */
class LeapFrogTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void jumpingOnYourHorseLeapsIt() {
    learn(1);
    AgilityMob horse = ride();

    jump();

    assertThat(horse.velocity().y()).isCloseTo(AgilityHighJump.launchVelocity(2.5D), within(1.0E-9D));
  }

  @Test
  void theTopLevelLeapsHigher() {
    learn(3);
    AgilityMob horse = ride();

    jump();

    assertThat(horse.velocity().y()).isCloseTo(AgilityHighJump.launchVelocity(4.5D), within(1.0E-9D));
  }

  @Test
  void aJumpOnFootLeapsNothing() {
    learn(3);
    AgilityMob horse = AgilityMob.at(bench, "horse", 0.5D, 0.5D);
    horse.trait(EntityTrait.VEHICLE);

    jump();

    assertThat(horse.velocity().y()).isZero();
  }

  @Test
  void anAimedAirDashSendsTheWolfOnFoot() {
    learn(3);
    AgilityMob wolf = AgilityMob.at(bench, "wolf", 1.5D, 0.5D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 6.5D);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    assertThat(wolf.target()).isSameAs(target);
    assertThat(wolf.velocity().z()).isPositive();
    assertThat(wolf.velocity().y()).isPositive();
  }

  private AgilityMob ride() {
    AgilityMob horse = AgilityMob.at(bench, "horse", 0.5D, 0.5D);
    horse.trait(EntityTrait.VEHICLE);
    horse.addPassenger(bench.player);
    return horse;
  }

  private void jump() {
    bench.adapt.post(new PlayerInputEvent(bench.player,
        new PlayerInput(false, false, false, false, true, false, false)));
  }

  private void learn(int level) {
    bench.ability("agility", "taming", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
