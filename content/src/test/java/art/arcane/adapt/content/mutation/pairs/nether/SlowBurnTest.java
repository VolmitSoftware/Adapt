package art.arcane.adapt.content.mutation.pairs.nether;

import static org.assertj.core.api.Assertions.within;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SlowBurnTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void partOfTheBurnIsDeferred() {
    SlowBurn ability = nether.learn(AbilitySlot.THIRD, 1, SlowBurn.class);
    ability.getConfig().leechChance = 0D;

    assertThat(nether.burn(10D).damage()).isLessThanOrEqualTo(7D);
    assertThat(ability.debt(nether.bench.player)).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void theDebtIsPaidBackOverTime() {
    SlowBurn ability = nether.learn(AbilitySlot.THIRD, 3, SlowBurn.class);
    ability.getConfig().leechChance = 0D;
    nether.burn(4D);

    nether.bench.advance(41);

    assertThat(ability.debt(nether.bench.player)).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void aLeechMomentPaysOffAHeart() {
    SlowBurn ability = nether.learn(AbilitySlot.THIRD, 3, SlowBurn.class);
    ability.getConfig().leechChance = 1D;

    nether.burn(10D);

    assertThat(ability.debt(nether.bench.player)).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aPaybackDroppedAtLogoutIsArmedAgainOnRejoin() {
    SlowBurn ability = nether.learn(AbilitySlot.THIRD, 3, SlowBurn.class);
    ability.getConfig().leechChance = 0D;
    nether.bench.platform.scheduler().setRejectEntityTasks(true);
    nether.burn(4D);
    nether.bench.adapt.post(new PlayerQuitEvent(nether.bench.player));
    nether.bench.platform.scheduler().setRejectEntityTasks(false);
    nether.bench.adapt.join(nether.bench.player);
    nether.burn(4D);

    nether.bench.advance(41);

    assertThat(ability.debt(nether.bench.player)).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aPaybackThatRunsWhileOfflineKeepsTheDebt() {
    SlowBurn ability = nether.learn(AbilitySlot.THIRD, 3, SlowBurn.class);
    ability.getConfig().leechChance = 0D;
    nether.burn(4D);
    nether.bench.adapt.post(new PlayerQuitEvent(nether.bench.player));
    nether.bench.player.setOnline(false);
    nether.bench.advance(41);
    nether.bench.player.setOnline(true);
    nether.bench.adapt.join(nether.bench.player);

    nether.bench.advance(41);

    assertThat(ability.debt(nether.bench.player)).isCloseTo(1D, within(1.0E-9D));
  }
}
