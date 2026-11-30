package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Excavation: Crater Smash, Kicked Dust and Sandbag Brace. */
class ExcavationPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "excavation", SkillExcavation.class);
    k.holdMace();
    zombie = k.zombie(2.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void craterSmashBreaksTheSoftGroundAndFlingsAClod() {
    k.learn(AbilitySlot.FIRST, 1, CraterSmash.class);
    k.ground("dirt");

    k.smash(zombie, 4F);

    assertThat(k.bench.world.blockAt(0, SignatureBench.Y - 1, 0).isAir()).isTrue();
    assertThat(zombie.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void craterSmashWidensWithLevel() {
    k.learn(AbilitySlot.FIRST, 3, CraterSmash.class);
    for (int x = -1; x <= 1; x++) {
      for (int z = -1; z <= 1; z++) {
        k.bench.world.set(x, SignatureBench.Y - 1, z, "sand");
      }
    }

    k.smash(zombie, 4F);

    assertThat(k.bench.world.blockAt(1, SignatureBench.Y - 1, 1).isAir()).isTrue();
    assertThat(k.bench.world.blockAt(-1, SignatureBench.Y - 1, -1).isAir()).isTrue();
  }

  @Test
  void craterSmashLeavesStoneAlone() {
    k.learn(AbilitySlot.FIRST, 3, CraterSmash.class);
    k.ground("stone");

    k.smash(zombie, 4F);

    assertThat(k.bench.world.blockAt(0, SignatureBench.Y - 1, 0).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void kickedDustBlindsMobsAroundAWindburstOnSand() {
    k.learn(AbilitySlot.SECOND, 2, KickedDust.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.ground("sand");

    k.smash(zombie, 4F);

    assertThat(zombie.effect(Id.minecraft("blindness")).durationTicks()).isEqualTo(40);
  }

  @Test
  void kickedDustNeedsAFallHighEnoughForWindburst() {
    k.learn(AbilitySlot.SECOND, 2, KickedDust.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.ground("sand");

    k.smash(zombie, 1F);

    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isFalse();
  }

  @Test
  void sandbagBraceHoldsYouFastOnSoftGround() {
    SandbagBrace ability = k.learn(AbilitySlot.THIRD, 1, SandbagBrace.class);
    k.ground("gravel");

    k.smash(zombie, 4F);

    assertThat(sandbag(ability)).isNotNull();
    assertThat(sandbag(ability).amount()).isEqualTo(1D);
  }

  @Test
  void sandbagBraceNeedsSoftGround() {
    SandbagBrace ability = k.learn(AbilitySlot.THIRD, 1, SandbagBrace.class);
    k.ground("stone");

    k.smash(zombie, 4F);

    assertThat(sandbag(ability)).isNull();
  }

  private AttributeMod sandbag(SandbagBrace ability) {
    return k.bench.player.modifier(Attributes.KNOCKBACK_RESISTANCE,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "sandbag-kb"));
  }
}
