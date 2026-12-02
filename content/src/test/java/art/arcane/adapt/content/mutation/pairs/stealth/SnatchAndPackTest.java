package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Crafting, second ability: Snatch and Pack presses snatched items into blocks. */
class SnatchAndPackTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void ingotsReachingNineArePackedIntoABlock() {
    bench.ability("stealth", "crafting", AbilitySlot.SECOND, 1);
    bench.handler("stealth", "crafting", AbilitySlot.SECOND, SnatchAndPack.class).getConfig().pulseMillis = 0L;
    bench.player.setSneaking(true);
    PairTests.move(bench, 0D);
    bench.player.inventory().addItem(bench.platform.host().items().create(Id.minecraft("iron_ingot")).copyWithAmount(10));

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_block"), 1)).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("iron_ingot"), 1)).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("iron_ingot"), 2)).isFalse();
  }

  @Test
  void cropsWaitForTheSecondLevel() {
    bench.ability("stealth", "crafting", AbilitySlot.SECOND, 1);
    bench.handler("stealth", "crafting", AbilitySlot.SECOND, SnatchAndPack.class).getConfig().pulseMillis = 0L;
    bench.player.setSneaking(true);
    PairTests.move(bench, 0D);
    bench.player.inventory().addItem(bench.platform.host().items().create(Id.minecraft("wheat")).copyWithAmount(9));

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("hay_block"), 1)).isFalse();
  }

  @Test
  void renamedIngotsAreNeverPacked() {
    bench.ability("stealth", "crafting", AbilitySlot.SECOND, 1);
    bench.handler("stealth", "crafting", AbilitySlot.SECOND, SnatchAndPack.class).getConfig().pulseMillis = 0L;
    bench.player.setSneaking(true);
    PairTests.move(bench, 0D);
    ItemRef token = bench.platform.host().items().create(Id.minecraft("iron_ingot")).copyWithAmount(5);
    token.setDisplayName("Token");
    bench.player.inventory().addItem(token);
    bench.player.inventory().addItem(bench.platform.host().items().create(Id.minecraft("iron_ingot")).copyWithAmount(5));

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_block"), 1)).isFalse();
    assertThat(bench.player.inventory().containsAtLeast(token, 5)).isTrue();
  }
}
