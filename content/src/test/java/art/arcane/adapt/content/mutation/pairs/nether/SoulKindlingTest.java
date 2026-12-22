package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Nether leading Enchanting, first ability: Soul Kindling searing with Fire Aspect and Flame and paying extra experience. */
class SoulKindlingTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillEnchanting.class, "enchanting");
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("fire_aspect", 2));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aFireAspectHitSearsForTheEnchantmentsBurnTime() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);

    nether.bench.kit.hit(nether.bench.player, zombie, 4D, false);

    assertThat(NetherBurn.state(zombie)).isNotNull();
    assertThat(NetherBurn.state(zombie).dps()).isCloseTo(2D, within(1.0E-9D));
    assertThat(NetherBurn.state(zombie).ticksLeft()).isEqualTo(160);
  }

  @Test
  void aHigherLevelSearsHarder() {
    nether.learn(AbilitySlot.FIRST, 3, SoulKindling.class);

    nether.bench.kit.hit(nether.bench.player, zombie, 4D, false);

    assertThat(NetherBurn.state(zombie).dps()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aFireProofMobStillTakesTheSear() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    FakeLiving skeleton = nether.mob("wither_skeleton", 1.2D, 2.4D);
    skeleton.trait(EntityTrait.MONSTER);

    nether.bench.kit.hit(nether.bench.player, skeleton, 4D, false);
    nether.bench.advance(45);

    assertThat(NetherBurn.state(skeleton)).isNotNull();
    assertThat(skeleton.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aFlameArrowSearsForFiveSeconds() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    nether.bench.player.holding(FakeItem.tool("bow", 385).enchant("flame", 1));
    FakeProjectile arrow = nether.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), nether.bench.player.location()));
    arrow.setShooter(nether.bench.player);
    nether.launch(arrow);

    nether.bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, nether.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));

    assertThat(NetherBurn.state(zombie)).isNotNull();
    assertThat(NetherBurn.state(zombie).ticksLeft()).isEqualTo(100);
  }

  @Test
  void aWeaponWithoutFireAspectDoesNotSear() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("sharpness", 3));

    nether.bench.kit.hit(nether.bench.player, zombie, 4D, false);

    assertThat(NetherBurn.state(zombie)).isNull();
  }

  @Test
  void aNaturalMobKilledWhileSearedDropsMultipliedExperience() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    nether.bench.kit.hit(nether.bench.player, zombie, 15D, false);

    assertThat(kill(zombie, 10).droppedExp()).isEqualTo(15);
  }

  @Test
  void theMultiplierRisesWithTheLevel() {
    nether.learn(AbilitySlot.FIRST, 3, SoulKindling.class);
    nether.bench.kit.hit(nether.bench.player, zombie, 15D, false);

    assertThat(kill(zombie, 10).droppedExp()).isEqualTo(25);
  }

  @Test
  void aMobThatTookCrammingDamageDropsNormalExperience() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    nether.bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.CRAMMING, Id.minecraft("cramming"), 1D, FinalDamage.IDENTITY));
    nether.bench.kit.hit(nether.bench.player, zombie, 15D, false);

    assertThat(kill(zombie, 10).droppedExp()).isEqualTo(10);
  }

  @Test
  void aMobThatTookAFallDropsNormalExperience() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    nether.bench.kit.hit(nether.bench.player, zombie, 15D, false);
    nether.bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.FALL, Id.minecraft("fall"), 1D, FinalDamage.IDENTITY));

    assertThat(kill(zombie, 10).droppedExp()).isEqualTo(10);
  }

  @Test
  void aMobYouDealtUnderSixtyPercentOfDropsNormalExperience() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    nether.bench.kit.hit(nether.bench.player, zombie, 8D, false);

    assertThat(kill(zombie, 10).droppedExp()).isEqualTo(10);
  }

  @Test
  void aSpawnerMobDropsNormalExperience() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    nether.bench.kit.hit(nether.bench.player, zombie, 15D, false);

    assertThat(kill(zombie, 10).droppedExp()).isEqualTo(10);
  }

  @Test
  void aMobNotSearedByYouDropsNormalExperience() {
    nether.learn(AbilitySlot.FIRST, 1, SoulKindling.class);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    nether.bench.kit.hit(nether.bench.player, zombie, 15D, false);

    assertThat(kill(zombie, 10).droppedExp()).isEqualTo(10);
  }

  private EntityDeathEvent kill(FakeLiving victim, int exp) {
    victim.setDead(true);
    return nether.bench.adapt.post(new EntityDeathEvent(victim, nether.bench.player, nether.bench.player, nether.bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), exp));
  }
}
