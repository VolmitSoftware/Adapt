package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Excavation, third ability: Earthbound Pearl softens pearl landings on soft ground. */
class EarthboundPearlTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPearlLandingOnSoftGroundHurtsHalfAtTheFirstLevel() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "excavation", AbilitySlot.THIRD, EarthboundPearl.class)).isNotNull();
    double hard = landOn("stone", "ender_pearl").damage();

    EntityDamageEvent soft = landOn("dirt", "ender_pearl");

    assertThat(soft.isCancelled()).isFalse();
    assertThat(soft.damage()).isCloseTo(hard / 2D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelTakesTheWholeLanding() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 3);

    assertThat(landOn("sand", "ender_pearl").isCancelled()).isTrue();
  }

  @Test
  void otherDamageOnSoftGroundStaysWhole() {
    bench.ability("rift", "excavation", AbilitySlot.THIRD, 3);
    double hard = landOn("stone", "magic").damage();

    assertThat(landOn("gravel", "magic").damage()).isEqualTo(hard);
  }

  @Test
  void aPlayerWhoHasNotLearnedItTakesTheFullLanding() {
    bench.kit.mutate("rift", "excavation");
    double hard = landOn("stone", "ender_pearl").damage();

    assertThat(landOn("dirt", "ender_pearl").damage()).isEqualTo(hard);
  }

  private EntityDamageEvent landOn(String ground, String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(ground));
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft(type), 4D,
        FinalDamage.IDENTITY));
  }
}
