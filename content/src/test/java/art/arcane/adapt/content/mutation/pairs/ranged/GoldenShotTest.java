package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Nether, third ability: Golden Shot hands a piglin gold and brings its barter to you. */
class GoldenShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving piglin;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillNether.class));
    archery = new Archery(bench);
    piglin = bench.world.add(new FakeLiving(Id.minecraft("piglin"), new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("gold_ingot"), 3));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShotPiglinTakesAnIngotUnhurtAndItsBarterComesToYou() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 1);

    EntityDamageByEntityEvent hit = archery.hit(archery.loose(), piglin, 3D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
    PiglinBarterEvent barter = bench.adapt.post(new PiglinBarterEvent(piglin, new FakeItem(Id.minecraft("gold_ingot"), 1),
        new ArrayList<>(List.of(new FakeItem(Id.minecraft("ender_pearl"), 2)))));
    assertThat(barter.outcome()).isEmpty();
    assertThat(bench.player.inventory().contains(Id.minecraft("ender_pearl"), 2)).isTrue();
  }

  @Test
  void aBarterLongAfterTheShotStaysWithThePiglin() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 3);
    archery.hit(archery.loose(), piglin, 3D);
    bench.advance(400);

    PiglinBarterEvent barter = bench.adapt.post(new PiglinBarterEvent(piglin, new FakeItem(Id.minecraft("gold_ingot"), 1),
        new ArrayList<>(List.of(new FakeItem(Id.minecraft("ender_pearl"), 2)))));

    assertThat(barter.outcome()).isNotEmpty();
    assertThat(bench.player.inventory().contains(Id.minecraft("ender_pearl"), 1)).isFalse();
  }

  @Test
  void aShotDuringTheCooldownHurtsThePiglin() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 1);
    archery.hit(archery.loose(), piglin, 3D);

    EntityDamageByEntityEvent second = archery.hit(archery.loose(), piglin, 3D);

    assertThat(second.isCancelled()).isFalse();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
  }

  @Test
  void withoutGoldTheArrowHurtsAsUsual() {
    bench.ability("ranged", "nether", AbilitySlot.THIRD, 3);
    bench.player.inventory().setOffHand(FakeItem.empty());

    assertThat(archery.hit(archery.loose(), piglin, 3D).isCancelled()).isFalse();
  }
}
