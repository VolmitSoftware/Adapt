package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Pickaxes leading Blocking, first ability: Miner's Bulwark blocks mob hits for two seconds after each natural break. */
class MinersBulwarkTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem shield;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBlocking.class));
    PickaxeKit.pickaxe(bench);
    shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
    bench.world.set(0, 60, 1, "stone").set(0, 61, 1, "stone").set(2, 60, 1, "stone");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("pickaxe", "blocking", AbilitySlot.FIRST, level);
  }

  private void mine() {
    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));
  }

  private EntityDamageByEntityEvent hit(FakeLiving from, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, from, from, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private FakeLiving zombieAt(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  @Test
  void aMobHitFromBehindWithinTwoSecondsOfANaturalBreakIsBlocked() {
    learn(1);
    mine();

    EntityDamageByEntityEvent hit = hit(zombieAt(0.5D, -2.5D), 6D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(shield.damage()).isEqualTo(6);
  }

  @Test
  void aHitBeforeAnyBreakIsNotBlocked() {
    learn(1);

    assertThat(hit(zombieAt(0.5D, -2.5D), 6D).isCancelled()).isFalse();
    assertThat(shield.damage()).isZero();
  }

  @Test
  void theWindowEndsAfterTwoSeconds() {
    learn(1);
    mine();
    bench.advance(45);

    assertThat(hit(zombieAt(0.5D, -2.5D), 6D).isCancelled()).isFalse();
  }

  @Test
  void aPlayerHitIsNotBlocked() {
    learn(1);
    mine();
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, -2.5D);

    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, rival, rival,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 6D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(shield.damage()).isZero();
  }

  @Test
  void theWindowEndsWhenTheMainHandLeavesThePickaxe() {
    learn(1);
    bench.player.inventory().setItem(1, FakeItem.tool("iron_sword", 250));
    mine();

    bench.adapt.post(new PlayerItemHeldEvent(bench.player, 0, 1));

    assertThat(hit(zombieAt(0.5D, -2.5D), 6D).isCancelled()).isFalse();
  }

  @Test
  void theWindowEndsWhenThePlayerAttacks() {
    learn(1);
    mine();
    FakeLiving victim = zombieAt(0.5D, 3.5D);

    bench.kit.hit(bench.player, victim, 2D, false);

    assertThat(hit(zombieAt(0.5D, -2.5D), 6D).isCancelled()).isFalse();
  }

  @Test
  void aPlacedBlockDoesNotOpenTheWindow() {
    learn(1);
    BlockRef placed = bench.world.blockAt(0, 60, 1);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(placed, bench.player);
      PickaxeKit.mine(bench, placed);
    } finally {
      marks.uninstall();
    }

    assertThat(hit(zombieAt(0.5D, -2.5D), 6D).isCancelled()).isFalse();
  }

  @Test
  void anAxeBlowOnTheShieldDisablesIt() {
    learn(1);
    mine();
    FakeLiving raider = zombieAt(0.5D, -2.5D);
    raider.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    assertThat(hit(raider, 6D).isCancelled()).isTrue();

    assertThat(bench.player.hasCooldown(BlockingShields.SHIELD)).isTrue();
    assertThat(hit(zombieAt(1.5D, -2.5D), 6D).isCancelled()).isFalse();
  }

  @Test
  void theFirstLevelCoversBackAndSidesOnly() {
    learn(1);
    mine();

    assertThat(hit(zombieAt(3.5D, 0.5D), 4D).isCancelled()).isTrue();
    assertThat(hit(zombieAt(3.5D, 3.5D), 4D).isCancelled()).isFalse();
    assertThat(hit(zombieAt(0.5D, 3.5D), 4D).isCancelled()).isFalse();
  }

  @Test
  void theSecondLevelCoversEveryDirection() {
    learn(2);
    mine();

    assertThat(hit(zombieAt(3.5D, 3.5D), 4D).isCancelled()).isTrue();
    assertThat(hit(zombieAt(0.5D, 3.5D), 4D).isCancelled()).isTrue();
  }

  @Test
  void theThirdLevelCutsExplosionsAndWearsTheShield() {
    learn(3);
    mine();

    EntityDamageEvent blast = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.BLOCK_EXPLOSION,
        Id.minecraft("explosion"), 10D, FinalDamage.IDENTITY));
    bench.advance(1);

    assertThat(blast.damage()).isCloseTo(2.5D, within(1.0E-9D));
    assertThat(shield.damage()).isEqualTo(10);
  }

  @Test
  void theSecondLevelLeavesExplosionsAlone() {
    learn(2);
    mine();

    EntityDamageEvent blast = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.BLOCK_EXPLOSION,
        Id.minecraft("explosion"), 10D, FinalDamage.IDENTITY));

    assertThat(blast.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aShieldOnItsLastPointTakesNothing() {
    learn(1);
    shield.setDamage(shield.maxDamage() - 1);
    mine();

    assertThat(hit(zombieAt(0.5D, -2.5D), 6D).isCancelled()).isFalse();
  }
}
