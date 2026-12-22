package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Architect, second ability: Wide Script grows wand faces and chalk fills with a wand's Efficiency. */
class WideScriptTest {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final int BASE_REACH = 3;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anEfficiencyVWandAtTheTopLevelGivesAThirteenWideFace() {
    learn(3);
    carry(5);

    assertThat(MasterBuilder.scaledFaceReach(bench.player, BASE_REACH)).isEqualTo(6);
  }

  @Test
  void theFaceIsCappedByTheAbilityLevel() {
    learn(1);
    carry(5);

    assertThat(MasterBuilder.scaledFaceReach(bench.player, BASE_REACH)).isEqualTo(4);
  }

  @Test
  void aSecondLevelFaceStopsAtElevenWide() {
    learn(2);
    carry(5);

    assertThat(MasterBuilder.scaledFaceReach(bench.player, BASE_REACH)).isEqualTo(5);
  }

  @Test
  void aWandWithoutEfficiencyChangesNothing() {
    learn(3);
    carry(0);

    assertThat(MasterBuilder.scaledFaceReach(bench.player, BASE_REACH)).isEqualTo(BASE_REACH);
  }

  @Test
  void lowEfficiencyGrowsLessThanHighEfficiency() {
    learn(3);
    carry(2);
    int small = MasterBuilder.scaledFaceReach(bench.player, BASE_REACH);
    carry(5);

    assertThat(small).isEqualTo(5);
    assertThat(MasterBuilder.scaledFaceReach(bench.player, BASE_REACH)).isEqualTo(6);
  }

  @Test
  void aLooseWandInTheInventoryCounts() {
    learn(3);
    bench.player.inventory().setItem(20, wand(2));

    assertThat(MasterBuilder.scaledFaceReach(bench.player, BASE_REACH)).isEqualTo(5);
  }

  @Test
  void theFillSpeedAndLimitScaleWithTheLevel() {
    WideScript script = learn(1);
    carry(5);
    double first = script.speed(bench.player, 8D);
    int firstLimit = script.limit(bench.player, 1000);

    assertThat(first).isEqualTo(12D);
    assertThat(firstLimit).isGreaterThan(1000);
    assertThat(script.speed(bench.player, 8D)).isEqualTo(12D);
  }

  @Test
  void theTopLevelFillsThreeTimesAsFast() {
    WideScript script = learn(3);
    carry(5);

    assertThat(script.speed(bench.player, 8D)).isEqualTo(24D);
    assertThat(script.limit(bench.player, 1000)).isGreaterThan(script.limit(bench.player, 500));
  }

  @Test
  void aFillWithoutAWandIsUntouched() {
    WideScript script = learn(3);

    assertThat(script.speed(bench.player, 8D)).isEqualTo(8D);
    assertThat(script.limit(bench.player, 1000)).isEqualTo(1000);
  }

  @Test
  void aWideFillStillDrawsEveryBlockFromTheInventory() {
    learn(3);
    carry(5);
    bench.player.holding(new FakeItem(Id.minecraft("stone"), 40));
    AtomicReference<BuildResult> done = new AtomicReference<>();
    BuildBatch.Builder batch = BuildBatch.of(bench.registry.getAdaptation(MasterBuilder.ID), bench.player).onDone(done::set);
    for (int x = 2; x < 12; x++) {
      batch.place(bench.world.blockAt(x, SignatureBench.Y, 0), FakeBlockState.of("stone"));
    }

    BuildBatches.start(batch.build());
    bench.advance(20);

    assertThat(done.get().placed()).isEqualTo(10);
    assertThat(bench.count(Id.minecraft("stone"))).isEqualTo(30);
  }

  @Test
  void placementInProtectedLandIsRefused() {
    learn(3);
    carry(5);
    bench.player.holding(new FakeItem(Id.minecraft("stone"), 8));
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    AtomicReference<BuildResult> done = new AtomicReference<>();
    try {
      BuildBatches.start(BuildBatch.of(bench.registry.getAdaptation(MasterBuilder.ID), bench.player)
          .place(bench.world.blockAt(2, SignatureBench.Y, 0), FakeBlockState.of("stone")).onDone(done::set).build());
      bench.advance(10);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(done.get().placed()).isZero();
    assertThat(bench.world.blockAt(2, SignatureBench.Y, 0).isAir()).isTrue();
  }

  @Test
  void anEfficiencyBookGoesOntoAChalkWandButNotAPlainStick() {
    learn(1);
    bench.platform.items().unsupported(EFFICIENCY, Id.minecraft("stick"));

    EnchantingBooks.Merge onWand = EnchantingBooks.merge(bench.player, ChalkWandItem.create(ChalkWandItem.Mode.LINE), Map.of(EFFICIENCY, 5));
    EnchantingBooks.Merge onStick = EnchantingBooks.merge(bench.player, FakeItem.of("stick"), Map.of(EFFICIENCY, 5));

    assertThat(onWand.added()).containsEntry(EFFICIENCY, 5);
    assertThat(onStick.added()).isEmpty();
  }

  @Test
  void withoutTheAbilityTheBookStaysOffTheWand() {
    bench.platform.items().unsupported(EFFICIENCY, Id.minecraft("stick"));

    EnchantingBooks.Merge merge = EnchantingBooks.merge(bench.player, ChalkWandItem.create(ChalkWandItem.Mode.LINE), Map.of(EFFICIENCY, 5));

    assertThat(merge.added()).isEmpty();
  }

  private WideScript learn(int level) {
    bench.ability("enchanting", "architect", AbilitySlot.SECOND, level);
    WideScript script = bench.handler("enchanting", "architect", AbilitySlot.SECOND, WideScript.class);
    script.getConfig().scanMillis = 0L;
    return script;
  }

  private static ItemRef wand(int efficiency) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.LINE);
    if (efficiency > 0) {
      wand.setEnchantment(EFFICIENCY, efficiency);
    }
    return wand;
  }

  private void carry(int efficiency) {
    bench.player.inventory().setItem(1, wand(efficiency));
  }

  private record Claim() implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
