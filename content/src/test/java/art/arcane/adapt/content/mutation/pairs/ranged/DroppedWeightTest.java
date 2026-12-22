package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Kinetics, third ability: Dropped Weight makes a lifted creature land hard. */
class DroppedWeightTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillKinetics.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void fullDrawCracksACreatureBackedAgainstStoneButPartialDrawsDoNot() {
    bench.ability("ranged", "kinetics", AbilitySlot.THIRD, 3);
    bench.upgrade("ranged", HuntersWeb.class, 1);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 9), FakeBlockState.of("stone"));
    assertThat(archery.hit(archery.loose(0.5F, new Vec3(0D, 0D, 1D)), zombie, 4D).damage()).isEqualTo(4D);
    assertThat(archery.hit(archery.loose(), zombie, 4D).damage()).isEqualTo(12D);
  }

  @Test
  void aLiftedCreatureTakesMoreFallDamageAndLosesArmor() {
    bench.ability("ranged", "kinetics", AbilitySlot.THIRD, 1);
    lift();

    EntityDamageEvent fall = land();

    assertThat(fall.damage()).isCloseTo(6D, within(1.0E-9D));
    DroppedWeight weight = bench.handler("ranged", "kinetics", AbilitySlot.THIRD, DroppedWeight.class);
    assertThat(zombie.modifier(Attributes.ARMOR, AdaptAttributeService.get().modifierKey(weight.getId().toString(), "cracked")))
        .isNotNull();
  }

  @Test
  void theTopLevelDoublesTheFall() {
    bench.ability("ranged", "kinetics", AbilitySlot.THIRD, 3);
    lift();

    assertThat(land().damage()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aCreatureCagedByHuntersWebIsTornFreeToRiseAndLandsHard() {
    bench.ability("ranged", "kinetics", AbilitySlot.THIRD, 3);

    snare();

    assertThat(zombie.hasEffect(Id.minecraft("levitation"))).isTrue();
    assertThat(webbed()).isFalse();
    assertThat(land().damage()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aFallWithoutTheLiftIsOrdinary() {
    bench.ability("ranged", "kinetics", AbilitySlot.THIRD, 3);
    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);

    assertThat(land().damage()).isEqualTo(4D);
  }

  private void lift() {
    bench.upgrade("ranged", HuntersWeb.class, 1);
    archery.hit(archery.loose(), zombie, 2D);
    zombie.addEffect(EffectInstance.of(Id.minecraft("levitation"), 40, 0));
    bench.advance(2);
  }

  private EntityDamageEvent land() {
    return bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.FALL, Id.minecraft("fall"), 4D, FinalDamage.IDENTITY));
  }

  private void snare() {
    bench.upgrade("ranged", HuntersWeb.class, 3);
    FakeProjectile arrow = archery.loose();
    HuntersWeb.WEB_LEVEL.set(arrow, 3);
    archery.hit(arrow, zombie, 2D);
    bench.advance(1);
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 8).type()).as("caged").isEqualTo(Id.minecraft("cobweb"));
    bench.advance(2);
  }

  private boolean webbed() {
    for (int y = SignatureBench.Y; y <= SignatureBench.Y + 2; y++) {
      if (bench.world.blockAt(0, y, 8).type().equals(Id.minecraft("cobweb"))) {
        return true;
      }
    }
    return bench.world.blockAt(1, SignatureBench.Y + 1, 8).type().equals(Id.minecraft("cobweb"))
        || bench.world.blockAt(0, SignatureBench.Y + 1, 9).type().equals(Id.minecraft("cobweb"));
  }
}
