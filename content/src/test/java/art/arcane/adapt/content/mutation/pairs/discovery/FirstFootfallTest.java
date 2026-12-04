package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Kinetics, third ability: First Footfall softens a landing in a new biome. */
class FirstFootfallTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void landingInANewBiomeHalvesTheFall() {
    bench.ability("discovery", "kinetics", AbilitySlot.THIRD, 1);
    DiscoveryBench.seeded(bench, "first-footfall");

    assertThat(fall().damage()).isEqualTo(4D);
  }

  @Test
  void theTopLevelTakesTheWholeFall() {
    bench.ability("discovery", "kinetics", AbilitySlot.THIRD, 3);
    DiscoveryBench.seeded(bench, "first-footfall");

    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void landingInAKnownBiomeHurtsAsUsual() {
    bench.ability("discovery", "kinetics", AbilitySlot.THIRD, 3);
    PlayerApi.profile(bench.profile).discover(DiscoveryKind.BIOME, Id.minecraft("plains").toString());

    assertThat(fall().damage()).isEqualTo(8D);
  }

  @Test
  void aBiomeSeenOnTheWayDownStillSoftensTheLanding() {
    bench.ability("discovery", "kinetics", AbilitySlot.THIRD, 1);
    DiscoveryBench.seeded(bench, "first-footfall");
    PlayerApi.profile(bench.profile).discover(DiscoveryKind.BIOME, Id.minecraft("plains").toString());

    assertThat(fall().damage()).isEqualTo(4D);
  }

  @Test
  void aSecondLandingInTheSameBiomeHurtsAsUsual() {
    bench.ability("discovery", "kinetics", AbilitySlot.THIRD, 1);
    DiscoveryBench.seeded(bench, "first-footfall");
    fall();

    assertThat(fall().damage()).isEqualTo(8D);
  }

  private EntityDamageEvent fall() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 8D,
        FinalDamage.IDENTITY));
  }
}
