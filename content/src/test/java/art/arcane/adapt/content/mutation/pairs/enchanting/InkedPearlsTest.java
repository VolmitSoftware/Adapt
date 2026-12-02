package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Rift, third ability: Inked Pearls soften or punch ender pearl landings. */
class InkedPearlsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void featherInkedPearlsLandWithoutDamage() {
    bench.ability("enchanting", "rift", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "rift", AbilitySlot.THIRD, InkedPearls.class)).isNotNull();
    ItemRef pearls = ink(4, "feather_falling").currentItem();

    land(pearls);

    assertThat(Moves.hurt(bench, bench.player, DamageCause.FALL, "ender_pearl", 5D).isCancelled()).isTrue();
  }

  @Test
  void punchInkedPearlsKnockBackMobsWhereYouLand() {
    bench.ability("enchanting", "rift", AbilitySlot.THIRD, 3);
    ItemRef pearls = ink(16, "punch").currentItem();
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 7D, 0D);

    land(pearls);

    assertThat(zombie.velocity().length()).isGreaterThan(0.5D);
  }

  @Test
  void theFirstLevelInksOnlySmallStacks() {
    bench.ability("enchanting", "rift", AbilitySlot.THIRD, 1);

    InventoryClickEvent click = ink(8, "feather_falling");

    assertThat(click.cursor().isEmpty()).isFalse();
  }

  @Test
  void punchInkedPearlsLeaveMobsYouMayNotHurtAlone() {
    bench.ability("enchanting", "rift", AbilitySlot.THIRD, 3);
    ItemRef pearls = ink(16, "punch").currentItem();
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 7D, 0D);
    TestMob dog = TestMob.spawn(bench.platform, "wolf", 5D, 0D);
    dog.trait(EntityTrait.TAMEABLE);
    dog.setTameOwner(bench.player.uuid());

    land(pearls);

    assertThat(zombie.velocity().length()).isGreaterThan(0.5D);
    assertThat(dog.velocity().length()).isZero();
  }

  private InventoryClickEvent ink(int pearls, String enchant) {
    return Moves.bookClick(bench, new FakeItem(Id.minecraft("ender_pearl"), pearls), Moves.book(enchant, 1));
  }

  private void land(ItemRef pearls) {
    FakeProjectile pearl = bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 6D, 61D, 0D, 0F, 0F)));
    pearl.setShooter(bench.player);
    pearl.setItem(pearls.copyWithAmount(1));
    bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt(6, 60, 0), BlockFace.UP));
  }
}
