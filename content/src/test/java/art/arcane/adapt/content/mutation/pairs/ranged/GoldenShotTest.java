package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFetch;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ranged leading Nether, third ability: Golden Shot turns a soft arrow at a calm piglin into a gold hand-off, and its
 * barter comes to you.
 */
class GoldenShotTest {
  private static final Id GOLD = Id.minecraft("gold_ingot");
  private static final Id PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private RangedMob piglin;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillNether.class));
    archery = new Archery(bench);
    piglin = bench.world.add(new RangedMob(Id.minecraft("piglin"), new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    bench.platform.host().track(piglin);
    bench.player.inventory().addItem(new FakeItem(GOLD, 3));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeProjectile soft() {
    return archery.loose(0.5F, new Vec3(0D, 0D, 1D));
  }

  private int carried() {
    int gold = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      gold += item != null && !item.isEmpty() && GOLD.equals(item.type()) ? item.amount() : 0;
    }
    return gold;
  }

  private PiglinBarterEvent barter() {
    return bench.adapt.post(new PiglinBarterEvent(piglin, new FakeItem(GOLD, 1),
        new ArrayList<>(List.of(new FakeItem(PEARL, 2)))));
  }

  @Test
  void aHalfDrawnArrowAtACalmPiglinHandsGoldFromTheInventory() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 1);

    EntityDamageByEntityEvent hit = archery.hit(soft(), piglin, 3D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(carried()).isEqualTo(2);
    assertThat(bench.world.items()).anySatisfy((FakeItemEntity item) -> assertThat(item.item().type()).isEqualTo(GOLD));
  }

  @Test
  void itsBarterFliesToTheShooter() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 1);
    archery.hit(soft(), piglin, 3D);

    PiglinBarterEvent barter = barter();

    assertThat(barter.outcome()).isEmpty();
    assertThat(bench.player.inventory().contains(PEARL, 2)).isTrue();
  }

  @Test
  void onlyThePiglinMayTakeTheIngotUntilItsTradeRunsOut() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 1);

    archery.hit(soft(), piglin, 3D);

    FakeItemEntity handed = bench.world.items().getFirst();
    assertThat(RangedFetch.collectable(handed, bench.player.uuid())).isFalse();
    bench.advance(200);
    assertThat(RangedFetch.collectable(handed, bench.player.uuid())).isTrue();
  }

  @Test
  void theOffHandIsNotNeeded() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 1);
    assertThat(bench.player.inventory().offHand() == null || bench.player.inventory().offHand().isEmpty()).isTrue();

    assertThat(archery.hit(soft(), piglin, 3D).isCancelled()).isTrue();
  }

  @Test
  void aFullDrawArrowHurtsThePiglinAsUsual() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 3);

    assertThat(archery.hit(archery.loose(), piglin, 3D).isCancelled()).isFalse();
    assertThat(carried()).isEqualTo(3);
  }

  @Test
  void anAngryPiglinTargetingYouIsHurtAsUsual() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 3);
    piglin.setTarget(bench.player);

    assertThat(archery.hit(soft(), piglin, 3D).isCancelled()).isFalse();
    assertThat(carried()).isEqualTo(3);
  }

  @Test
  void withoutGoldTheArrowHurtsAsUsual() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 3);
    bench.player.inventory().removeItem(GOLD, 3);

    assertThat(archery.hit(soft(), piglin, 3D).isCancelled()).isFalse();
  }

  @Test
  void aBabyPiglinIsHurtAsUsual() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 3);
    bench.platform.host().animals().setAge(piglin, -24000);

    assertThat(archery.hit(soft(), piglin, 3D).isCancelled()).isFalse();
    assertThat(carried()).isEqualTo(3);
  }

  @Test
  void theCooldownStopsASecondGift() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 1);
    archery.hit(soft(), piglin, 3D);
    bench.world.items().forEach((FakeItemEntity item) -> item.remove());

    EntityDamageByEntityEvent second = archery.hit(soft(), piglin, 3D);

    assertThat(second.isCancelled()).isFalse();
    assertThat(carried()).isEqualTo(2);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aBarterLongAfterTheShotStaysWithThePiglin() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 3);
    archery.hit(soft(), piglin, 3D);
    bench.advance(400);

    PiglinBarterEvent barter = barter();

    assertThat(barter.outcome()).isNotEmpty();
    assertThat(bench.player.inventory().contains(PEARL, 1)).isFalse();
  }
}
