package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Seaborne leading Golemancy, first ability: Storm Charge arcs Storm Strike lightning to your copper golems. */
class StormChargeTest {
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
  void stormStrikeOverdrivesYourCopperGolem() {
    sea.ability(AbilitySlot.FIRST, 1, StormCharge.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);
    SeaMob golem = copperGolem();
    FakeLiving zombie = sea.zombie(1D);

    try (MockedStatic<GolemancyRuntime> runtime = owned(golem)) {
      sea.punch(zombie, 1D);
      sea.lightning(zombie);
      sea.bench.advance(1);
    }

    assertThat(golem.hasEffect(Id.minecraft("speed"))).isTrue();
  }

  @Test
  void aStrangersGolemIsLeftAlone() {
    sea.ability(AbilitySlot.FIRST, 3, StormCharge.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);
    SeaMob golem = copperGolem();
    FakeLiving zombie = sea.zombie(1D);

    sea.punch(zombie, 1D);
    sea.lightning(zombie);
    sea.bench.advance(1);

    assertThat(golem.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  private SeaMob copperGolem() {
    return sea.bench.world.add(new SeaMob(Id.minecraft("copper_golem"), new Loc(sea.bench.world, 3.5D, SignatureBench.Y, 0.5D)));
  }

  private MockedStatic<GolemancyRuntime> owned(SeaMob golem) {
    return SeaGolems.bind(golem, sea.bench.player, GolemBody.COPPER, GolemCoreType.GUARDIAN);
  }
}
