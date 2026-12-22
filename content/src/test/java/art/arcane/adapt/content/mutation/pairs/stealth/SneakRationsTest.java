package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Pickaxe, second ability: Sneak Rations feeds you for ore mined crouched. */
class SneakRationsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void twoOresMinedCrouchedGiveTwoHungerAtTheFirstLevel() {
    bench.ability("stealth", "pickaxe", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "pickaxe", AbilitySlot.SECOND, SneakRations.class)).isNotNull();
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(10);

    mine("iron_ore");
    assertThat(bench.player.foodLevel()).isEqualTo(11);
    mine("iron_ore");

    assertThat(bench.player.foodLevel()).isEqualTo(12);
  }

  @Test
  void theTopLevelGivesFiveForTwoOres() {
    bench.ability("stealth", "pickaxe", AbilitySlot.SECOND, 3);
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(10);

    mine("coal_ore");
    mine("coal_ore");

    assertThat(bench.player.foodLevel()).isEqualTo(15);
  }

  @Test
  void stoneOrStandingMiningGivesNothing() {
    bench.ability("stealth", "pickaxe", AbilitySlot.SECOND, 3);
    bench.player.setFoodLevel(10);
    mine("iron_ore");
    bench.player.setSneaking(true);
    mine("stone");

    assertThat(bench.player.foodLevel()).isEqualTo(10);
  }

  private void mine(String type) {
    BlockPos pos = new BlockPos(3, SignatureBench.Y, 3);
    bench.world.set(pos, FakeBlockState.of(type));
    bench.breakBlock(bench.world.blockAt(pos));
  }

  @Test
  void eachCrouchedOreSendsAnOreCrumbToTheMinerAloneAndTheWholePointBites() {
    bench.ability("stealth", "pickaxe", AbilitySlot.SECOND, 1);
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(10);
    List<AdaptEffectEvent> crumbs = StealthCueLog.cues(bench, "sneak_rations");

    mine("iron_ore");
    mine("iron_ore");

    assertThat(crumbs).hasSize(2).allSatisfy((AdaptEffectEvent event) -> {
      assertThat(event.type()).isEqualTo(AdaptEffectEvent.Type.ATTACH);
      assertThat(event.entity()).isSameAs(bench.player);
      assertThat(event.args().id("block", null)).isEqualTo(Id.minecraft("iron_ore"));
      assertThat(event.args().vector("from", Vec3.ZERO)).isEqualTo(new Vec3(3.5D, SignatureBench.Y + 0.5D, 3.5D));
    });
    assertThat(crumbs.get(0).args().flag("bite")).isTrue();
    assertThat(crumbs.get(1).args().flag("bite")).isTrue();
  }

  @Test
  void aFullMinerGetsNoCrumb() {
    bench.ability("stealth", "pickaxe", AbilitySlot.SECOND, 3);
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(20);
    List<AdaptEffectEvent> crumbs = StealthCueLog.cues(bench, "sneak_rations");

    mine("iron_ore");

    assertThat(crumbs).isEmpty();
  }
}
