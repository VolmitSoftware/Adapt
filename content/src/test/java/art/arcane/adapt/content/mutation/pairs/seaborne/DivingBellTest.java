package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Golemancy, second ability: Diving Bell refills air beside your iron golem. */
class DivingBellTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void airRefillsBesideYourGolem() {
    DivingBell ability = sea.ability(AbilitySlot.SECOND, 1, DivingBell.class);
    sea.inWater(false);
    sea.bench.player.setRemainingAir(100);
    SeaMob golem = golem();

    try (MockedStatic<GolemancyRuntime> runtime = SeaGolems.bind(golem, sea.bench.player, GolemBody.IRON, GolemCoreType.GUARDIAN)) {
      ability.breathe(sea.bench.player);
    }

    assertThat(sea.bench.player.remainingAir()).isEqualTo(130);
  }

  @Test
  void aStrangersGolemGivesNoAir() {
    DivingBell ability = sea.ability(AbilitySlot.SECOND, 3, DivingBell.class);
    sea.inWater(false);
    sea.bench.player.setRemainingAir(100);
    golem();

    ability.breathe(sea.bench.player);

    assertThat(sea.bench.player.remainingAir()).isEqualTo(100);
  }

  private SeaMob golem() {
    return sea.bench.world.add(new SeaMob(Id.minecraft("iron_golem"), new Loc(sea.bench.world, 2D, SignatureBench.Y, 0.5D)));
  }
}
