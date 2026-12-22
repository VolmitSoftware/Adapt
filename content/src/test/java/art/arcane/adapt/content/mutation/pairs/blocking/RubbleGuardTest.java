package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.block.BlockFormEvent;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Pickaxe, first ability: Rubble Guard loads the shield from mining and guards the miner's back. */
class RubbleGuardTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;
  private int nextBlock;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "pickaxe", SkillPickaxes.class);
    shield.bench.player.inventory().setMainHand(FakeItem.tool("diamond_pickaxe", 1561));
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void eachSwungNaturalBlockAddsOneRubbleUpToTheFirstLevelCap() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);

    mine("stone", 3);
    assertThat(guard.rubble(shield.bench.player)).isEqualTo(3);
    mine("deepslate", 40);

    assertThat(guard.rubble(shield.bench.player)).isEqualTo(32);
  }

  @Test
  void theTopLevelHoldsSixtyFour() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 3, RubbleGuard.class);

    mine("netherrack", 70);

    assertThat(guard.rubble(shield.bench.player)).isEqualTo(64);
  }

  @Test
  void placedStoneGeneratorCobbleAndBoreExtrasAddNothing() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      BlockRef placed = rock("stone");
      XpProvenance.recordPlacement(placed, shield.bench.player);
      shield.bench.breakBlock(placed);
      BlockRef formed = rock("cobblestone");
      shield.bench.adapt.post(new BlockFormEvent(formed, formed.state(), null));
      shield.bench.breakBlock(formed);
    } finally {
      marks.uninstall();
    }
    BonusBreaks.breakBlock(shield.bench.player, rock("stone"), 0);

    assertThat(guard.rubble(shield.bench.player)).isZero();
  }

  @Test
  void aZombieFromBehindIsStoppedForOneRubblePerTwoDamage() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    mine("stone", 10);
    raise();

    EntityDamageByEntityEvent hit = behind(shield.zombie(0.5D, -1.5D), 6D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(guard.rubble(shield.bench.player)).isEqualTo(7);
  }

  @Test
  void tooLittleRubbleStopsOnlyWhatItCovers() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    mine("stone", 2);
    raise();

    EntityDamageByEntityEvent hit = behind(shield.zombie(0.5D, -1.5D), 10D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isCloseTo(6D, within(1.0E-6D));
    assertThat(guard.rubble(shield.bench.player)).isZero();
  }

  @Test
  void aPlayerFromBehindIsHalvedNotBlocked() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    mine("stone", 10);
    raise();
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, -1.5D);

    EntityDamageByEntityEvent hit = behind(rival, 6D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isCloseTo(3D, within(1.0E-6D));
    assertThat(guard.rubble(shield.bench.player)).isEqualTo(8);
  }

  @Test
  void anAxeDisabledShieldOrALoweredOneGuardsNothing() {
    shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    mine("stone", 10);
    shield.shield();

    assertThat(behind(shield.zombie(0.5D, -1.5D), 6D).isCancelled()).isFalse();
    raise();
    shield.bench.player.setCooldown(Id.minecraft("shield"), 100);
    assertThat(behind(shield.zombie(0.5D, -1.5D), 6D).isCancelled()).isFalse();
  }

  @Test
  void shieldWearIsPaidInRubbleWhileItLasts() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    shield.shield();
    mine("stone", 1);

    assertThat(wear(3).damage()).isZero();
    assertThat(guard.rubble(shield.bench.player)).isZero();
    assertThat(wear(3).damage()).isEqualTo(3);
  }

  @Test
  void rubbleIsLostOnDeath() {
    RubbleGuard guard = shield.ability(AbilitySlot.FIRST, 1, RubbleGuard.class);
    mine("stone", 5);

    shield.bench.adapt.post(new PlayerDeathEvent(shield.bench.player, null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0,
        false, false, 0, 0, 0));

    assertThat(guard.rubble(shield.bench.player)).isZero();
  }

  private void raise() {
    shield.shield();
    shield.bench.player.setBlocking(true);
  }

  /** A melee hit vanilla's shield does not catch, as one from behind. */
  private EntityDamageByEntityEvent behind(LivingRef attacker, double damage) {
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(shield.bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, BlockedDamage.NONE));
  }

  private PlayerItemDamageEvent wear(int amount) {
    FakePlayer player = shield.bench.player;
    return shield.bench.adapt.post(new PlayerItemDamageEvent(player, player.inventory().offHand(), amount, amount));
  }

  private void mine(String type, int blocks) {
    for (int block = 0; block < blocks; block++) {
      shield.bench.breakBlock(rock(type));
    }
  }

  private BlockRef rock(String type) {
    int index = nextBlock++;
    int x = 4 + index % 16;
    int z = 4 + index / 16;
    shield.bench.world.set(x, Y - 3, z, type);
    return shield.bench.world.blockAt(x, Y - 3, z);
  }
}
