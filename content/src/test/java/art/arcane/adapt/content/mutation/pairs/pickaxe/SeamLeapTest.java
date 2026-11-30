package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Agility, third ability: Seam Leap pulls you up to a far ore. */
class SeamLeapTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAgility.class));
    bench.kit.mutate("pickaxe", "agility");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    PickaxeKit.learn(bench, "agility", Skyrunner.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClickOnAFarOrePullsYouTowardIt() {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.THIRD, 1);
    wall(4);

    click();

    assertThat(bench.player.velocity().z()).isGreaterThan(0D);
    assertThat(bench.player.hasEffect(Id.minecraft("slow_falling"))).isTrue();
  }

  @Test
  void anOreBeyondTheReachIsLeft() {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.THIRD, 1);
    wall(8);

    click();

    assertThat(bench.player.hasEffect(Id.minecraft("slow_falling"))).isFalse();
  }

  private void wall(int z) {
    for (int y = 58; y <= 66; y++) {
      bench.world.set(0, y, z, "iron_ore");
    }
  }

  private void click() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
