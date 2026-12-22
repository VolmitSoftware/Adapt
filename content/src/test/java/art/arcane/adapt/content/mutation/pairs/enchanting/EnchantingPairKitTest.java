package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The book lookup, slot charging and attacker resolution several Enchanting abilities share. */
class EnchantingPairKitTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theMainHandBookComesFirst() {
    bench.player.inventory().setItem(3, Moves.book("sharpness", 1));
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
    bench.player.holding(Moves.book("sharpness", 1));

    assertThat(EnchantingPairKit.bookSlot(bench.player)).isEqualTo(bench.player.inventory().heldSlot());
  }

  @Test
  void theOffHandBookComesBeforeTheHotbar() {
    bench.player.holding(FakeItem.tool("diamond_sword", 1561));
    bench.player.inventory().setItem(3, Moves.book("sharpness", 1));
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    assertThat(EnchantingPairKit.bookSlot(bench.player)).isEqualTo(EnchantingPairKit.OFF_HAND_SLOT);
  }

  @Test
  void aHotbarBookIsFoundButNotOneInTheBackpack() {
    bench.player.holding(FakeItem.tool("diamond_sword", 1561));
    bench.player.inventory().setItem(20, Moves.book("sharpness", 1));
    assertThat(EnchantingPairKit.bookSlot(bench.player)).isEqualTo(-1);

    bench.player.inventory().setItem(3, Moves.book("sharpness", 1));

    assertThat(EnchantingPairKit.bookSlot(bench.player)).isEqualTo(3);
  }

  @Test
  void chargingAHotbarSlotRaisesItsBook() {
    bench.player.holding(FakeItem.tool("diamond_sword", 1561));
    bench.player.inventory().setItem(3, Moves.book("sharpness", 1));

    assertThat(EnchantingPairKit.chargeSlot(bench.player, 3, EnchantingPairKit.ECHO_THRESHOLD)).isTrue();

    assertThat(bench.player.inventory().item(3).storedEnchantments().get(SHARPNESS)).isEqualTo(2);
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("diamond_sword"));
  }

  @Test
  void chargingAHandStillRaisesTheBookInIt() {
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    assertThat(EnchantingPairKit.charge(bench.player, Hand.OFF_HAND, EnchantingPairKit.ECHO_THRESHOLD)).isTrue();

    assertThat(bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS)).isEqualTo(2);
  }

  @Test
  void aSlotWithoutABookChargesNothing() {
    bench.player.inventory().setItem(3, FakeItem.tool("diamond_sword", 1561));

    assertThat(EnchantingPairKit.chargeSlot(bench.player, 3, EnchantingPairKit.ECHO_THRESHOLD)).isFalse();
  }

  @Test
  void aMobOrTheMobThatShotIsTheAttackerButAPlayerIsNot() {
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    TestMob skeleton = TestMob.spawn(bench.platform, "skeleton", 4.5D, 0D);
    FakePlayer other = bench.platform.player("Other", 3.5D, SignatureBench.Y, 0.5D);

    assertThat(EnchantingPairKit.nonPlayerAttacker(hit(zombie))).isSameAs(zombie);
    assertThat(EnchantingPairKit.nonPlayerAttacker(hit(other))).isNull();
    assertThat(EnchantingPairKit.nonPlayerAttacker(hit(arrow(skeleton)))).isSameAs(skeleton);
    assertThat(EnchantingPairKit.nonPlayerAttacker(hit(arrow(other)))).isNull();
  }

  private ProjectileRef arrow(LivingRef shooter) {
    return (ProjectileRef) bench.world.spawn(Id.minecraft("arrow"), shooter.location(), (EntityRef entity) ->
        ((ProjectileRef) entity).setShooter(shooter));
  }

  private EntityDamageByEntityEvent hit(EntityRef damager) {
    return new EntityDamageByEntityEvent(bench.player, damager, damager, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY);
  }
}
