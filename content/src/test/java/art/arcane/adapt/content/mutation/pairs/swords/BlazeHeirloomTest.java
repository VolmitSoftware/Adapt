package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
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

/** Swords leading Nether, second ability: Blaze Heirloom sets targets alight once the heirloom has killed blazes. */
class BlazeHeirloomTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillNether.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anHeirloomThatKilledEnoughBlazesSetsItsTargetsAlight() {
    learn(1);
    Kills.kill(bench, blaze());
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(bench.player.inventory().mainHand().data().get(BlazeHeirloom.BLAZE_KILLS_KEY)).isEqualTo(1);
    assertThat(zombie.fireTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelBurnsLonger() {
    learn(3);
    Kills.kill(bench, blaze());
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(zombie.fireTicks()).isEqualTo(140);
  }

  @Test
  void beforeTheBlazeKillsTheBladeStaysCold() {
    learn(3);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(zombie.fireTicks()).isLessThanOrEqualTo(0);
  }

  private void learn(int level) {
    bench.ability("swords", "nether", AbilitySlot.SECOND, level);
    BlazeHeirloom ability = bench.handler("swords", "nether", AbilitySlot.SECOND, BlazeHeirloom.class);
    ability.getConfig().blazeKillsByLevel = new int[]{1, 1, 1};
    SwordsHeirloomEdge heirloom = PairAbility.owned(SwordsHeirloomEdge.ID, SwordsHeirloomEdge.class);
    Kills.original(bench, "swords", SwordsHeirloomEdge.ID, SwordsHeirloomEdge.class, heirloom.getMaxLevel());
    bench.player.inventory().mainHand().data().set(SwordsHeirloomEdge.FLAG_KEY, (byte) 1);
  }

  private FakeLiving blaze() {
    return bench.world.add(new FakeLiving(Id.minecraft("blaze"), new Loc(bench.world, 2.5D, SignatureBench.Y, 2.5D)));
  }
}
