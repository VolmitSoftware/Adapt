package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Swords, second ability: Hamstring Shot slows running targets with heavy arrows. */
class HamstringShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillSwords.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.setVelocity(new Vec3(0.3D, 0D, 0D));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void heavyArrowsTransferTheRunnersSpeedToTheArcher() {
    bench.ability("ranged", "swords", AbilitySlot.SECOND, 3);
    bench.upgrade("ranged", Stormshot.class, 1);
    archery.hit(archery.loose(), zombie, 3D);
    assertThat(zombie.velocity().x()).isZero();
    assertThat(bench.player.effect(Id.minecraft("speed")).amplifier()).isEqualTo(1);
  }

  @Test
  void aHeavyArrowSlowsARunningTarget() {
    bench.ability("ranged", "swords", AbilitySlot.SECOND, 1);
    bench.upgrade("ranged", Stormshot.class, 1);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, slowKey())).isNotNull();
  }

  @Test
  void aStandingTargetIsNotSlowed() {
    bench.ability("ranged", "swords", AbilitySlot.SECOND, 3);
    bench.upgrade("ranged", Stormshot.class, 1);
    zombie.setVelocity(Vec3.ZERO);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, slowKey())).isNull();
  }

  @Test
  void aLightArrowDoesNotHamstring() {
    bench.ability("ranged", "swords", AbilitySlot.SECOND, 3);

    archery.hit(archery.loose(), zombie, 3D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, slowKey())).isNull();
  }

  private Id slowKey() {
    HamstringShot shot = bench.handler("ranged", "swords", AbilitySlot.SECOND, HamstringShot.class);
    return AdaptAttributeService.get().modifierKey(shot.getId().toString(), "hamstring");
  }
}
