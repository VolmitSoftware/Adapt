package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Crafting, third ability: Headsman's Due drops heads on Executioner's Edge kills. */
class HeadsmansDueTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillCrafting.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id ZOMBIE_HEAD = Id.minecraft("zombie_head");

  @Test
  void anExecutionOfAZombieDropsItsHead() {
    learn(1);

    Kills.execute(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(Kills.dropped(bench, ZOMBIE_HEAD)).isEqualTo(1);
  }

  @Test
  void aKillAtFullHealthIsNoExecution() {
    learn(3);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(Kills.dropped(bench, ZOMBIE_HEAD)).isZero();
  }

  @Test
  void aSpiderHasNoHeadToDrop() {
    learn(3);
    FakeLiving spider = Kills.healthy(bench.world.add(new FakeLiving(Id.minecraft("spider"),
        new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D))));

    Kills.execute(bench, spider);

    assertThat(bench.world.items()).isEmpty();
  }

  private void learn(int level) {
    bench.ability("swords", "crafting", AbilitySlot.THIRD, level);
    HeadsmansDue ability = bench.handler("swords", "crafting", AbilitySlot.THIRD, HeadsmansDue.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    Kills.verdict(bench);
  }
}
