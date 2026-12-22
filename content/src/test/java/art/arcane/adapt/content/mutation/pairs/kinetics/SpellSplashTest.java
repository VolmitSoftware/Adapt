package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Enchanting, second ability: Spell Splash spreads the mace's enchantments over the smash's area. */
class SpellSplashTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving struck;
  private FakeLiving near;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "enchanting", SkillEnchanting.class);
    struck = k.zombie(1.5D, 0.5D);
    near = k.zombie(3.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void fireAspectSetsTheAreaAlightAtSixtyPercentAndLeavesTheStruckCreatureToVanilla() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("fire_aspect", 2);

    k.smash(struck, 4F);

    assertThat(near.fireTicks()).isEqualTo(96);
    assertThat(struck.fireTicks()).isZero();
  }

  @Test
  void smiteHitsTheUndeadInTheCraterAtSixtyPercentPlusTheEnchantmentBonus() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("smite", 5);

    k.smash(struck, 4F);

    assertThat(near.damageTaken()).isCloseTo((12.5D * 0.6D) + 2D, within(1.0E-9D));
    assertThat(struck.damageTaken()).isZero();
  }

  @Test
  void aHigherLevelSplashesTheFullEnchantmentAndMoreBonus() {
    k.learn(AbilitySlot.SECOND, 3, SpellSplash.class);
    mace().enchant("smite", 5);

    k.smash(struck, 4F);

    assertThat(near.damageTaken()).isCloseTo(12.5D + 4D, within(1.0E-9D));
  }

  @Test
  void everyWeaponEnchantmentOnTheMaceAddsBonusDamage() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("density", 3).enchant("breach", 2).enchant("unbreaking", 3);

    k.smash(struck, 4F);

    assertThat(near.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aMaceWithNoWeaponEnchantmentsSplashesNothing() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("unbreaking", 3);

    k.smash(struck, 4F);

    assertThat(near.damageTaken()).isZero();
    assertThat(near.fireTicks()).isZero();
  }

  @Test
  void creaturesOutsideTheAreaAreUntouched() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    FakeLiving far = k.zombie(8.5D, 0.5D);
    mace().enchant("fire_aspect", 1);

    k.smash(struck, 4F);

    assertThat(far.fireTicks()).isZero();
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void knockbackThrowsTheAreaAwayFromTheImpact() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("knockback", 2);

    k.smash(struck, 4F);

    assertThat(near.velocity().x()).isPositive();
    assertThat(near.velocity().y()).isPositive();
  }

  @Test
  void killsFromTheSplashDropAsTheMacesLooting() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("smite", 1).enchant("looting", 3);
    k.smash(struck, 4F);

    EntityDeathEvent died = die(near);

    assertThat(died.lootingLevel()).isEqualTo(3);
  }

  @Test
  void aSpawnerCreatureDropsNoExtraLoot() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("smite", 1).enchant("looting", 3);
    MobOrigin.record(near, CreatureSpawnEvent.Reason.SPAWNER);
    k.smash(struck, 4F);

    EntityDeathEvent died = die(near);

    assertThat(died.lootingLevel()).isEqualTo(-1);
  }

  @Test
  void aCreatureTheSplashNeverHurtGetsNoLooting() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    FakeLiving far = k.zombie(8.5D, 0.5D);
    mace().enchant("smite", 1).enchant("looting", 3);
    k.smash(struck, 4F);

    EntityDeathEvent died = die(far);

    assertThat(died.lootingLevel()).isEqualTo(-1);
  }

  @Test
  void playersTakeHalfOfTheSplash() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    FakePlayer rival = k.bench.world.add(new FakePlayer("Rival", new Loc(k.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    mace().enchant("smite", 5).enchant("fire_aspect", 1);

    k.smash(struck, 4F);

    assertThat(rival.damageTaken()).isCloseTo(2D, within(1.0E-9D));
    assertThat(rival.fireTicks()).isEqualTo(24);
  }

  @Test
  void protectionStopsTheSplash() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("fire_aspect", 1);
    Protector deny = new Denial();
    AdaptApi.protection().register(deny);
    try {
      k.smash(struck, 4F);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(near.fireTicks()).isZero();
  }

  @Test
  void onSpigotTheSplashFollowsTheMaceSmashHit() {
    k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);
    mace().enchant("fire_aspect", 2);

    try (MockedStatic<AdaptApi> api = k.bukkit()) {
      k.smash(struck, 4F);
      assertThat(near.fireTicks()).isZero();
      k.bench.adapt.post(k.damage(struck, "mace_smash", 20D));
      k.bench.advance(2);
    }

    assertThat(near.fireTicks()).isEqualTo(96);
  }

  @Test
  void theShareAndBonusScaleWithTheLevel() {
    SpellSplash ability = k.learn(AbilitySlot.SECOND, 1, SpellSplash.class);

    assertThat(ability.getConfig().shareByLevel).containsExactly(0.6D, 0.8D, 1D);
    assertThat(ability.getConfig().perEnchantByLevel).containsExactly(2D, 3D, 4D);
  }

  private FakeItem mace() {
    FakeItem mace = FakeItem.tool("mace", 500);
    k.bench.player.holding(mace);
    return mace;
  }

  private EntityDeathEvent die(FakeLiving victim) {
    EntityDeathEvent event = new EntityDeathEvent(victim, k.bench.player, k.bench.player, k.bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0);
    event.setLootRoller((int level) -> List.of(FakeItem.of("bone")));
    return k.bench.adapt.post(event);
  }

  /** Refuses every PvE and PvP check, as a protected region does. */
  private static final class Denial implements Protector {
    @Override
    public String name() {
      return "region";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVE && check != ProtectionCheck.PVP;
    }
  }
}
