package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Pickaxes leading Unarmed, second ability: Warmed Grip speeds the pickaxe on stone after a bare-hand kill. */
class WarmedGripTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private double before;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillUnarmed.class));
    bench.kit.mutate("pickaxe", "unarmed");
    bench.player.holding(FakeItem.empty());
    before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFistKillSpeedsTheNextStoneBreak() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 1);

    PickaxeKit.kill(bench, zombie());
    PickaxeKit.pickaxe(bench);
    dig("stone");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isCloseTo(before * 1.2D, within(1.0E-6));
  }

  @Test
  void aSwordKillOpensNoWindow() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    PickaxeKit.kill(bench, zombie());
    PickaxeKit.pickaxe(bench);
    dig("stone");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void aSpawnerMobKillOpensNoWindow() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 3);
    FakeLiving zombie = zombie();
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    PickaxeKit.kill(bench, zombie);
    PickaxeKit.pickaxe(bench);
    dig("stone");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void theBonusEndsOnADirtBlock() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 1);
    PickaxeKit.kill(bench, zombie());
    PickaxeKit.pickaxe(bench);
    dig("stone");

    dig("dirt");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void bareHandsGetNoBonusOnStone() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 3);
    PickaxeKit.kill(bench, zombie());

    dig("stone");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void theWindowRunsOut() throws InterruptedException {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 1);
    bench.handler("pickaxe", "unarmed", AbilitySlot.SECOND, WarmedGrip.class).getConfig().durationMillisByLevel =
        new long[]{10L, 10L, 10L};
    PickaxeKit.kill(bench, zombie());
    Thread.sleep(30L);

    PickaxeKit.pickaxe(bench);
    dig("stone");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void aPactCatchAloneOpensNoWindow() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 3);
    PickaxeKit.pickaxe(bench);
    PickaxeKit.pactCatch(bench);

    dig("stone");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void eachStoneBlockInTheWindowShedsDustOnce() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 1);
    List<AdaptEffectEvent> bites = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_WARM_GRIP_BITE);
    List<AdaptEffectEvent> arms = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_STONE_DUST_ARMS);

    PickaxeKit.kill(bench, zombie());
    PickaxeKit.pickaxe(bench);
    dig("stone");
    dig("stone");
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.set(3, 60, 2, "stone").blockAt(3, 60, 2),
        bench.player.inventory().mainHand(), false));

    assertThat(arms).singleElement().satisfies((AdaptEffectEvent arm) -> assertThat(arm.entity()).isSameAs(bench.player));
    assertThat(bites).hasSize(2);
    assertThat(bites.get(0).args().has("direction")).isTrue();
  }

  @Test
  void noDustIsShedOutsideAWindow() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 1);
    List<AdaptEffectEvent> bites = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_WARM_GRIP_BITE);
    PickaxeKit.pickaxe(bench);

    dig("stone");

    assertThat(bites).isEmpty();
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 2D, 61D, 2D);
  }

  private void dig(String type) {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.set(2, 60, 2, type).blockAt(2, 60, 2),
        bench.player.inventory().mainHand(), false));
    bench.advance(1);
  }
}
