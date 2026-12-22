package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Crafting, second ability: Tide Mending repairs a thrown trident with a prismarine shard. */
class TideMendingTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillCrafting.class, "crafting");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aBlockedThrowNeverSpendsAShard() {
    sea.ability(AbilitySlot.SECOND, 3, TideMending.class);
    sea.bench.player.inventory().addItem(FakeItem.of("prismarine_shard"));
    FakeProjectile trident = worn();
    sea.tridentHit(trident, sea.zombie(3D), 0D);
    assertThat(sea.bench.count(Id.minecraft("prismarine_shard"))).isOne();
    assertThat(trident.item().damage()).isEqualTo(20);
  }

  @Test
  void slightWearKeepsTheShardUntilYouCrouch() {
    sea.ability(AbilitySlot.SECOND, 3, TideMending.class);
    sea.bench.player.inventory().addItem(FakeItem.of("prismarine_shard"));
    FakeProjectile trident = worn();
    trident.setItem(FakeItem.tool("trident", 250).withDamage(2));
    sea.tridentHit(trident, sea.zombie(3D), 4D);
    assertThat(sea.bench.count(Id.minecraft("prismarine_shard"))).isOne();
    assertThat(trident.item().damage()).isEqualTo(2);
    sea.bench.player.setSneaking(true);
    sea.tridentHit(trident, sea.zombie(3D), 4D);
    assertThat(sea.bench.count(Id.minecraft("prismarine_shard"))).isZero();
    assertThat(trident.item().damage()).isZero();
  }

  @Test
  void aHitSpendsAShardToMendTheTrident() {
    sea.ability(AbilitySlot.SECOND, 1, TideMending.class);
    sea.bench.player.inventory().addItem(FakeItem.of("prismarine_shard"));
    FakeProjectile trident = worn();

    sea.tridentHit(trident, sea.zombie(3D), 4D);

    assertThat(trident.item().damage()).isEqualTo(12);
    assertThat(sea.bench.count(Id.minecraft("prismarine_shard"))).isZero();
  }

  @Test
  void theTopLevelMendsTwentyPoints() {
    sea.ability(AbilitySlot.SECOND, 3, TideMending.class);
    sea.bench.player.inventory().addItem(FakeItem.of("prismarine_shard"));
    FakeProjectile trident = worn();

    sea.tridentHit(trident, sea.zombie(3D), 4D);

    assertThat(trident.item().damage()).isZero();
  }

  @Test
  void withoutAShardNothingIsMended() {
    sea.ability(AbilitySlot.SECOND, 3, TideMending.class);
    FakeProjectile trident = worn();

    sea.tridentHit(trident, sea.zombie(3D), 4D);

    assertThat(trident.item().damage()).isEqualTo(20);
  }

  private FakeProjectile worn() {
    FakeProjectile trident = sea.throwTrident();
    trident.setItem(FakeItem.tool("trident", 250).withDamage(20));
    return trident;
  }
}
