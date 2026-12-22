package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Agility, first ability: Windcut strikes every creature an Air Dash passes with the held weapon. */
class WindcutTest {
  private static final double ATTACK = 6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner skyrunner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAgility.class));
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, ATTACK);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashThroughThreeZombiesHitsEachOnceWithItsSharpness() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));
    List<TestMob> pack = List.of(zombie(1.3D, 0.5D), zombie(-0.3D, 0.5D), zombie(0.5D, 1.3D));
    TestMob far = zombie(8D, 8D);

    dash();
    bench.advance(10);

    for (TestMob zombie : pack) {
      assertThat(zombie.damageTaken()).isCloseTo(0.6D * ATTACK + 1.5D, within(1.0E-6D));
    }
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theTopLevelSwingsTheWholeWeapon() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));
    TestMob zombie = zombie(1.3D, 0.5D);

    dash();

    assertThat(zombie.damageTaken()).isCloseTo(ATTACK + 1.5D, within(1.0E-6D));
  }

  @Test
  void eachLevelStrikesItsMostCreatures() {
    assertThat(struckOfFive(1)).isEqualTo(3);
    stop();
    start();
    assertThat(struckOfFive(2)).isEqualTo(4);
    stop();
    start();
    assertThat(struckOfFive(3)).isEqualTo(5);
  }

  @Test
  void aBareHandDashStrikesNothing() {
    learn(3);
    TestMob zombie = zombie(1.3D, 0.5D);

    dash();

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aNaturalKillReadiesAnotherDashOnceAtTheTopLevel() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    TestMob first = zombie(1.3D, 0.5D);
    TestMob second = zombie(-0.3D, 0.5D);
    first.setHealth(1D);
    second.setHealth(1D);

    dash();

    assertThat(first.isDead()).isTrue();
    assertThat(second.isDead()).isTrue();
    assertThat(charges()).isEqualTo(full());
  }

  @Test
  void aPlayerTakesHalfAndAPlayerKillReadiesNothing() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakePlayer rival = bench.platform.player("Rival", 1.3D, SignatureBench.Y, 0.5D);

    dash();

    assertThat(20D - rival.health()).isCloseTo(0.5D * ATTACK, within(1.0E-6D));

    FakePlayer weak = bench.platform.player("Weak", 1.3D, SignatureBench.Y, 0.5D);
    weak.setHealth(1D);
    landAndDash();

    assertThat(weak.isDead()).isTrue();
    assertThat(charges()).isEqualTo(full() - 1);
  }

  @Test
  void aSpawnerKillReadiesNothing() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    TestMob zombie = zombie(1.3D, 0.5D);
    zombie.setHealth(1D);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    dash();

    assertThat(zombie.isDead()).isTrue();
    assertThat(charges()).isEqualTo(full() - 1);
  }

  @Test
  void aPetAndAProtectedCreatureAreNotStruck() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    TestMob pet = TestMob.spawn(bench.platform, "wolf", 1.3D, 0.5D);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(bench.player.uuid());
    TestMob guarded = zombie(-0.3D, 0.5D);
    Protector claim = new Guarded(guarded.uuid());
    AdaptApi.protection().register(claim);
    try {
      dash();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(pet.damageTaken()).isZero();
    assertThat(guarded.damageTaken()).isZero();
  }

  private int struckOfFive(int level) {
    learn(level);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    List<TestMob> pack = List.of(zombie(1.3D, 0.5D), zombie(-0.3D, 0.5D), zombie(0.5D, 1.3D), zombie(0.5D, -0.3D),
        zombie(1.2D, 1.2D));
    dash();
    bench.advance(10);
    return (int) pack.stream().filter((TestMob zombie) -> zombie.damageTaken() > 0D).count();
  }

  private void learn(int level) {
    bench.ability("enchanting", "agility", AbilitySlot.FIRST, level);
    skyrunner = AgilityRig.learn(bench, Skyrunner.class, 1);
  }

  private void dash() {
    AgilityRig.sprintJump(bench);
    AgilityRig.leftClickAir(bench);
  }

  private void landAndDash() {
    bench.advance(20);
    dash();
  }

  private int charges() {
    return skyrunner.charges.getOrDefault(bench.player.uuid(), 0);
  }

  private int full() {
    return skyrunner.getMidAirCharges(1);
  }

  private TestMob zombie(double x, double z) {
    return TestMob.spawn(bench.platform, "zombie", x, z);
  }

  /** A claim that refuses every action on one creature. */
  private record Guarded(UUID creature) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return victim == null || !victim.uuid().equals(creature);
    }
  }
}
