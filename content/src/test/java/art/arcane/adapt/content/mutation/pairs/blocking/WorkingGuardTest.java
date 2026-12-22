package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Pickaxe, third ability: Working Guard keeps the off-hand shield up while you mine. */
class WorkingGuardTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private ShieldBench shield;
  private FakePlayer player;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "pickaxe", SkillPickaxes.class);
    player = shield.bench.player;
    player.inventory().setMainHand(FakeItem.tool("diamond_pickaxe", 1561));
    shield.shield();
    shield.bench.world.set(0, Y, 2, "deepslate");
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aSwingAtStoneLetsTheShieldTakeHalfAZombieHitForTwoDurability() {
    shield.ability(AbilitySlot.THIRD, 1, WorkingGuard.class);

    swing(rock());
    EntityDamageByEntityEvent hit = hit(shield.zombie(0.5D, -1.5D));

    assertThat(hit.damage()).isCloseTo(3D, within(1.0E-6D));
    assertThat(player.inventory().offHand().damage()).isEqualTo(2);
  }

  @Test
  void theTopLevelStopsTheWholeHit() {
    shield.ability(AbilitySlot.THIRD, 3, WorkingGuard.class);

    swing(rock());

    assertThat(hit(shield.zombie(2.5D, 0.5D)).damage()).isZero();
  }

  @Test
  void aHitAfterTheWindowLandsInFull() throws InterruptedException {
    WorkingGuard guard = shield.ability(AbilitySlot.THIRD, 3, WorkingGuard.class);
    guard.getConfig().windowMillis = 30L;

    swing(rock());
    Thread.sleep(80L);

    assertThat(hit(shield.zombie(0.5D, -1.5D)).damage()).isEqualTo(6D);
  }

  @Test
  void placedStoneOpensNoGuard() {
    shield.ability(AbilitySlot.THIRD, 3, WorkingGuard.class);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      BlockRef placed = rock();
      XpProvenance.recordPlacement(placed, player);

      swing(placed);

      assertThat(hit(shield.zombie(0.5D, -1.5D)).damage()).isEqualTo(6D);
    } finally {
      marks.uninstall();
    }
  }

  @Test
  void theIntervalLetsTheNextHitThrough() {
    shield.ability(AbilitySlot.THIRD, 3, WorkingGuard.class);

    swing(rock());
    assertThat(hit(shield.zombie(0.5D, -1.5D)).damage()).isZero();

    assertThat(hit(shield.zombie(-1.5D, 0.5D)).damage()).isEqualTo(6D);
  }

  @Test
  void anAxeDisablesTheShieldAndEndsTheGuard() {
    shield.ability(AbilitySlot.THIRD, 3, WorkingGuard.class);
    FakeLiving brute = shield.zombie(0.5D, -1.5D);
    brute.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    swing(rock());

    assertThat(hit(brute).damage()).isEqualTo(6D);
    assertThat(player.hasCooldown(SHIELD)).isTrue();
    assertThat(hit(shield.zombie(-1.5D, 0.5D)).damage()).isEqualTo(6D);
  }

  @Test
  void rubbleFromRubbleGuardPaysInsteadOfDurabilityAndNoCounterStackIsGained() {
    RubbleGuard rubble = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    shield.bench.kit.learn("blocking", "pickaxe", AbilitySlot.THIRD, 3);
    shield.bench.world.set(3, Y, 3, "stone");
    shield.bench.breakBlock(shield.bench.world.blockAt(3, Y, 3));
    assertThat(rubble.rubble(player)).isEqualTo(1);

    swing(rock());
    assertThat(hit(shield.zombie(0.5D, -1.5D)).damage()).isZero();

    assertThat(rubble.rubble(player)).isZero();
    assertThat(player.inventory().offHand().damage()).isZero();
    assertThat(ShieldAbility.Guard.stacks(player)).isZero();
  }

  private BlockRef rock() {
    return shield.bench.world.blockAt(0, Y, 2);
  }

  private void swing(BlockRef block) {
    shield.bench.adapt.post(new BlockDamageEvent(player, block, player.inventory().mainHand(), false));
  }

  private EntityDamageByEntityEvent hit(LivingRef attacker) {
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY, BlockedDamage.NONE));
  }
}
