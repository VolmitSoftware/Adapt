package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Taming, second ability: Kennel Yard heals pets resting by your bed. */
class KennelYardTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "taming", SkillTaming.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aSittingPetByYourBedHealsWhileYouAreAway() {
    KennelYard yard = rig.learn(AbilitySlot.SECOND, 1, KennelYard.class);
    rig.place(40, SignatureBench.Y, 40, "red_bed");
    FakeLiving wolf = pet(40.5D, 42.5D);
    wolf.setHealth(5D);

    yard.onTick();
    rig.bench.advance(2);

    assertThat(wolf.health()).isGreaterThan(5D);
  }

  @Test
  void aPetStandingUpGetsSpeed() {
    KennelYard yard = rig.learn(AbilitySlot.SECOND, 1, KennelYard.class);
    rig.place(40, SignatureBench.Y, 40, "red_bed");
    FakeLiving wolf = pet(40.5D, 42.5D);
    yard.onTick();
    rig.bench.advance(2);
    rig.bench.platform.host().animals().setSitting(wolf, false);

    yard.onTick();
    rig.bench.advance(2);

    assertThat(wolf.hasEffect(Id.minecraft("speed"))).isTrue();
  }

  @Test
  void aBedPlacedBeforeARestartStillHealsPetsAfterIt() {
    rig.learn(AbilitySlot.SECOND, 1, KennelYard.class);
    rig.place(40, SignatureBench.Y, 40, "red_bed");

    rig.bench.restart();
    KennelYard yard = rig.bench.handler("architect", "taming", AbilitySlot.SECOND, KennelYard.class);
    FakeLiving wolf = pet(40.5D, 42.5D);
    wolf.setHealth(5D);
    yard.onTick();
    rig.bench.advance(2);

    assertThat(wolf.health()).isGreaterThan(5D);
  }

  private FakeLiving pet(double x, double z) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(rig.bench.world, x, SignatureBench.Y, z));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(rig.bench.player.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    rig.bench.world.add(wolf);
    rig.bench.platform.host().animals().setSitting(wolf, true);
    return wolf;
  }
}
