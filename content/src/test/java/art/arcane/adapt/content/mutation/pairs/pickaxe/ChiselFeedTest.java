package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Golemancy, second ability: Chisel Feed turns iron chips into golem repairs. */
class ChiselFeedTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeGolems golems;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillGolemancy.class));
    bench.kit.mutate("pickaxe", "golemancy");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.upgrade("pickaxe", Motherlode.class, 1);
    golems = new PickaxeGolems(bench.world, bench.player);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void aChipMendsTheHurtGolem() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.SECOND, 1);
    PickaxeMob golem = golems.golem(GolemBody.IRON, 3.5D, 10D, List.of(), List.of(), null);

    chip();

    assertThat(golem.health()).isEqualTo(12D);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(2);
  }

  @Test
  void aGolemAtFullHealthIsNotFed() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.SECOND, 3);
    golems.golem(GolemBody.IRON, 3.5D, 20D, List.of(), List.of(), null);

    chip();

    assertThat(bench.player.inventory().mainHand().damage()).isZero();
  }

  private void chip() {
    BlockRef ore = bench.world.set(2, 61, 1, "iron_ore").blockAt(2, 61, 1);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), ore, BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
