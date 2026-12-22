package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Brewing, third ability: Vitriol spends a harmful brew to let the shovel cut natural rock. */
class VitriolTest {
  private static final int Y = SignatureBench.Y;
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id STONE = Id.minecraft("stone");
  private static final DataKey<Integer> QUARTERS_USED = DataKey.adapt("brewing_quarters_used", DataCodecs.INT);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBrewing.class));
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
    bench.platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(SPEED, 3600, 0));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "brewing", AbilitySlot.THIRD, level, Map.of());
    assertThat(bench.handler("excavation", "brewing", AbilitySlot.THIRD, Vitriol.class)).isNotNull();
  }

  private void hold(String potion) {
    bench.player.inventory().setOffHand(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft(potion)));
  }

  private void press() {
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  private boolean soft() {
    return ExcavationBlocks.softFor(bench.player, STONE);
  }

  private int quartersUsed() {
    ItemRef bottle = bench.player.inventory().offHand();
    return bottle == null ? 0 : bottle.data().getOrDefault(QUARTERS_USED, 0);
  }

  @Test
  void theSpadeKeySpendsOneQuarterOfAHarmfulPotionAndOpensTheWindow() {
    learn(1);
    hold("poison");
    assertThat(soft()).isFalse();

    press();

    assertThat(soft()).isTrue();
    assertThat(BrewingDoses.opened(bench.player.inventory().offHand())).isTrue();
    assertThat(quartersUsed()).isEqualTo(1);
  }

  @Test
  void noHarmfulPotionOpensNoWindow() {
    learn(3);
    hold("swiftness");

    press();

    assertThat(soft()).isFalse();
    assertThat(BrewingDoses.opened(bench.player.inventory().offHand())).isFalse();
  }

  @Test
  void stoneDugDuringTheWindowDropsNothingAndBreaksAtOnce() {
    learn(1);
    hold("poison");
    press();
    BlockRef block = bench.world.set(3, Y - 1, 3, "stone").blockAt(3, Y - 1, 3);

    BlockDamageEvent hit = bench.adapt.post(new BlockDamageEvent(bench.player, block,
        bench.player.inventory().mainHand(), false));
    BlockBreakEvent broke = bench.breakBlock(block);

    assertThat(hit.instaBreak()).isTrue();
    assertThat(broke.dropItems()).isFalse();
    assertThat(broke.experience()).isZero();
  }

  @Test
  void oresInAFaceAreLeftStanding() {
    learn(1);
    Ground.landshaper(bench);
    for (int x = -1; x <= 1; x++) {
      for (int y = Y - 1; y <= Y + 1; y++) {
        bench.world.set(x, y, 3, "stone");
      }
    }
    bench.world.set(1, Y, 3, "iron_ore");
    hold("poison");
    press();

    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, Y, 3));
    bench.advance(5);

    assertThat(bench.world.blockAt(0, Y + 1, 3).isAir()).as("the face cut the stone").isTrue();
    assertThat(bench.world.blockAt(1, Y, 3).type()).isEqualTo(Id.minecraft("iron_ore"));
  }

  @Test
  void placedStoneIsNotDissolved() {
    learn(1);
    Ground.landshaper(bench);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      for (int x = -1; x <= 1; x++) {
        for (int y = Y - 1; y <= Y + 1; y++) {
          bench.world.set(x, y, 3, "stone");
        }
      }
      BlockRef placed = bench.world.blockAt(0, Y + 1, 3);
      XpProvenance.recordPlacement(placed, bench.player);
      hold("poison");
      press();

      BlockDamageEvent hit = bench.adapt.post(new BlockDamageEvent(bench.player, placed,
          bench.player.inventory().mainHand(), false));
      bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, Y, 3));
      bench.advance(5);

      assertThat(hit.instaBreak()).isFalse();
      assertThat(bench.world.blockAt(1, Y + 1, 3).isAir()).as("natural stone beside it went").isTrue();
      assertThat(bench.world.blockAt(0, Y + 1, 3).type()).isEqualTo(STONE);
    } finally {
      store.uninstall();
    }
  }

  @Test
  void theWindowEndsAtTheLevelsDuration() {
    learn(1);
    hold("poison");
    press();

    bench.advance(590);
    boolean late = soft();
    bench.advance(20);

    assertThat(late).isTrue();
    assertThat(soft()).isFalse();
  }

  @Test
  void theHigherLevelKeepsTheWindowOpenLonger() {
    learn(3);
    hold("poison");
    press();

    bench.advance(1190);

    assertThat(soft()).isTrue();
  }

  @Test
  void dissolvingRockNeverRefillsThePotion() {
    learn(1);
    hold("poison");
    press();

    for (int i = 0; i < 6; i++) {
      bench.breakBlock(bench.world.set(3 + i, Y - 1, 3, "stone").blockAt(3 + i, Y - 1, 3));
    }
    press();

    assertThat(quartersUsed()).as("one quarter for the open window, none back").isEqualTo(1);
  }

  @Test
  void atLevelThreeTheFaceDosesMobsThatTouchIt() {
    learn(3);
    hold("poison");
    press();
    FakeLiving zombie = Ground.hostile(bench, bench.handler("excavation", "brewing", AbilitySlot.THIRD, Vitriol.class),
        3.5D, Y, 4.5D);

    bench.breakBlock(bench.world.set(3, Y, 3, "stone").blockAt(3, Y, 3));
    bench.advance(12);

    assertThat(zombie.effect(POISON)).isNotNull();
  }

  @Test
  void belowLevelThreeTheFaceDosesNothing() {
    learn(2);
    hold("poison");
    press();
    FakeLiving zombie = Ground.hostile(bench, bench.handler("excavation", "brewing", AbilitySlot.THIRD, Vitriol.class),
        3.5D, Y, 4.5D);

    bench.breakBlock(bench.world.set(3, Y, 3, "stone").blockAt(3, Y, 3));
    bench.advance(12);

    assertThat(zombie.effect(POISON)).isNull();
  }
}
