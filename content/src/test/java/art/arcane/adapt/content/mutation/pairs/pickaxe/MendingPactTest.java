package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.Experience;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Enchanting, second ability: Mending Pact feeds a worn Mending pickaxe with experience. */
class MendingPactTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeEntity orb;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillEnchanting.class));
    bench.kit.mutate("pickaxe", "enchanting");
    bench.player.setLevel(0);
    bench.player.setExpProgress(0F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCaughtMendingPickaxePullsNearbyOrbsIn() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 1);
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 100).enchant("mending", 1));
    orb();

    PickaxeKit.pactCatch(bench);

    assertThat(orb.location().distance(bench.player.location())).isLessThan(1D);
  }

  @Test
  void thePullStreaksAtMostThreeOrbsAndGathersOnThePlayer() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 100).enchant("mending", 1));
    for (int extra = 0; extra < 5; extra++) {
      orb();
    }
    List<AdaptEffectEvent> streaks = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_ORB_STREAK);
    List<AdaptEffectEvent> gathers = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_ORB_GATHER);

    PickaxeKit.pactCatch(bench);

    assertThat(streaks).hasSize(MendingPact.STREAKS);
    assertThat(streaks.get(0).args().entity("target", null)).isEqualTo(bench.player.uuid());
    assertThat(gathers).singleElement().satisfies((AdaptEffectEvent gather) -> {
      assertThat(gather.entity()).isSameAs(bench.player);
      assertThat(gather.args().flag("bar")).isFalse();
    });
  }

  @Test
  void theBarDrawGathersFromTheBar() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 2);
    bench.player.setLevel(10);
    bench.player.setExpProgress(0.5F);
    FakeItem pickaxe = mendingPickaxe(80);
    List<AdaptEffectEvent> gathers = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_ORB_GATHER);

    wear(pickaxe);

    assertThat(gathers).singleElement().satisfies((AdaptEffectEvent gather) -> assertThat(gather.args().flag("bar")).isTrue());
  }

  @Test
  void aPickaxeWithoutMendingLeavesTheOrbs() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 100));
    orb();

    PickaxeKit.pactCatch(bench);

    assertThat(orb.location().x()).isEqualTo(5.5D);
  }

  @Test
  void aLowMendingPickaxePullsOrbsWithoutThePact() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 1);
    FakeItem pickaxe = mendingPickaxe(80);
    orb();

    wear(pickaxe);

    assertThat(orb.location().distance(bench.player.location())).isLessThan(1D);
  }

  @Test
  void withNoOrbsNearThePartialBarPaysTwoDurabilityPerPoint() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 2);
    bench.player.setLevel(10);
    bench.player.setExpProgress(0.5F);
    int before = Experience.points(bench.player);
    FakeItem pickaxe = mendingPickaxe(80);

    wear(pickaxe);

    assertThat(Experience.points(bench.player)).isEqualTo(before - 8);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(64);
  }

  @Test
  void theDrawNeverTakesAWholeLevel() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.setLevel(30);
    FakeItem pickaxe = mendingPickaxe(80);

    wear(pickaxe);

    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(80);
  }

  @Test
  void theDrawStopsAtTheLevelFloor() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.setLevel(3);
    Experience.setPoints(bench.player, Experience.points(bench.player) + 3);
    FakeItem pickaxe = mendingPickaxe(80);

    wear(pickaxe);

    assertThat(bench.player.level()).isEqualTo(3);
    assertThat(Experience.points(bench.player)).isEqualTo(27);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(74);
  }

  @Test
  void aHealthyPickaxeDoesNothing() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.setLevel(10);
    bench.player.setExpProgress(0.5F);
    FakeItem pickaxe = mendingPickaxe(20);
    orb();

    wear(pickaxe);

    assertThat(orb.location().x()).isEqualTo(5.5D);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(20);
  }

  @Test
  void theBarDrawStopsAtFullDurability() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.setLevel(10);
    bench.player.setExpProgress(0.5F);
    int before = Experience.points(bench.player);
    FakeItem pickaxe = FakeItem.tool("diamond_pickaxe", 4).enchant("mending", 1).withDamage(3);
    bench.player.holding(pickaxe);

    wear(pickaxe);

    assertThat(bench.player.inventory().mainHand().damage()).isZero();
    assertThat(Experience.points(bench.player)).isEqualTo(before - 2);
  }

  private void orb() {
    orb = bench.world.add(new FakeEntity(Id.minecraft("experience_orb"), new Loc(bench.world, 5.5D, 61D, 0.5D))
        .trait(EntityTrait.EXPERIENCE_ORB));
  }

  private FakeItem mendingPickaxe(int damage) {
    FakeItem pickaxe = FakeItem.tool("diamond_pickaxe", 100).enchant("mending", 1).withDamage(damage);
    bench.player.holding(pickaxe);
    return pickaxe;
  }

  private void wear(FakeItem pickaxe) {
    bench.adapt.post(new PlayerItemDamageEvent(bench.player, pickaxe, 1, 1));
  }
}
