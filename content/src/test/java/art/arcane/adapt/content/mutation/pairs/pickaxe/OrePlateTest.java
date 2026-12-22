package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Pickaxes leading Blocking, third ability: Ore Plate turns mined ore into shield plates that pay for blocked hits. */
class OrePlateTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem shield;
  private OrePlate plate;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBlocking.class));
    PickaxeKit.pickaxe(bench);
    shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("pickaxe", "blocking", AbilitySlot.THIRD, level);
    plate = bench.handler("pickaxe", "blocking", AbilitySlot.THIRD, OrePlate.class);
  }

  private BlockRef ore(String type, int x) {
    return bench.world.set(x, 60, 3, type).blockAt(x, 60, 3);
  }

  private void mine(String type, int x) {
    PickaxeKit.mine(bench, ore(type, x));
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  /** The attacker's hit lands on the raised shield, which takes all of it. */
  private EntityDamageByEntityEvent block(EntityRef from, double damage) {
    bench.player.setBlocking(true);
    BlockedDamage all = (double base) -> base;
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(bench.player, from, from,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, all));
  }

  @Test
  void eachOreFamilyAddsItsPlates() {
    learn(1);

    mine("iron_ore", 0);
    assertThat(plate.plates(bench.player)).isEqualTo(1);
    mine("deepslate_diamond_ore", 1);
    assertThat(plate.plates(bench.player)).isEqualTo(4);
    mine("ancient_debris", 2);
    assertThat(plate.plates(bench.player)).isEqualTo(9);
    mine("lapis_ore", 3);
    mine("stone", 4);
    assertThat(plate.plates(bench.player)).isEqualTo(10);
  }

  @Test
  void plateCountStopsAtTheLevelCap() {
    learn(1);

    for (int index = 0; index < 4; index++) {
      mine("ancient_debris", index);
    }

    assertThat(plate.plates(bench.player)).isEqualTo(12);
  }

  @Test
  void aHigherLevelHoldsMoreAndHurtsMore() {
    learn(3);
    for (int index = 0; index < 7; index++) {
      mine("ancient_debris", index);
    }
    FakeLiving attacker = zombie();

    block(attacker, 4D);

    assertThat(plate.plates(bench.player)).isEqualTo(31);
    assertThat(attacker.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aBlockedHitSpendsOnePlateHurtsAndShovesTheAttacker() {
    learn(1);
    mine("diamond_ore", 0);
    FakeLiving attacker = zombie();

    block(attacker, 6D);

    assertThat(plate.plates(bench.player)).isEqualTo(2);
    assertThat(attacker.damageTaken()).isCloseTo(2D, within(1.0E-9D));
    assertThat(attacker.velocity().z()).isPositive();
  }

  @Test
  void aPlatedBlockCostsTheShieldNothing() {
    learn(1);
    mine("iron_ore", 0);

    block(zombie(), 6D);
    shield.setDamage(shield.damage() + 6);
    bench.advance(1);

    assertThat(shield.damage()).isZero();
  }

  @Test
  void aBlockWithNoPlatesWearsTheShieldAndHurtsNobody() {
    learn(1);
    FakeLiving attacker = zombie();

    block(attacker, 6D);
    shield.setDamage(shield.damage() + 6);
    bench.advance(1);

    assertThat(shield.damage()).isEqualTo(6);
    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void aBlockedArrowDropsDead() {
    learn(1);
    mine("coal_ore", 0);
    FakeLiving archer = zombie();
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 0.5D, 62.5D, 3.5D)));
    arrow.setShooter(archer);

    bench.player.setBlocking(true);
    BlockedDamage all = (double base) -> base;
    BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(bench.player, arrow, archer,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, all));

    assertThat(plate.plates(bench.player)).isZero();
    assertThat(arrow.isValid()).isFalse();
    assertThat(archer.damageTaken()).isZero();
  }

  @Test
  void placedOreGivesNoPlate() {
    learn(1);
    BlockRef placed = ore("diamond_ore", 0);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(placed, bench.player);
      PickaxeKit.mine(bench, placed);
    } finally {
      marks.uninstall();
    }

    assertThat(plate.plates(bench.player)).isZero();
  }

  @Test
  void theCountSurvivesARelog() {
    learn(1);
    mine("gold_ore", 0);
    mine("emerald_ore", 1);

    bench.restart();

    OrePlate again = bench.handler("pickaxe", "blocking", AbilitySlot.THIRD, OrePlate.class);
    assertThat(again.plates(bench.player)).isEqualTo(4);
  }
}
