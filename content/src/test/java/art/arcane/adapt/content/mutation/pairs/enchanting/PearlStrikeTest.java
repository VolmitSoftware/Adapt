package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Rift, third ability: Pearl Strike lands a pearl hit behind a mob and multiplies the opening hit. */
class PearlStrikeTest {
  private static final double SWING = 5D;
  private static final double SHARPNESS_FIVE = 3D;
  private static final double Y = SignatureBench.Y;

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

  private PearlStrike learn(int level) {
    bench.ability("enchanting", "rift", AbilitySlot.THIRD, level);
    bench.player.holding(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5));
    return bench.handler("enchanting", "rift", AbilitySlot.THIRD, PearlStrike.class);
  }

  private TestMob zombie() {
    return TestMob.spawn(bench.platform, "zombie", 4D, 0D);
  }

  private FakeProjectile pearl() {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 4D, Y + 1D, -0.5D));
    pearl.setShooter(bench.player);
    return bench.world.add(pearl);
  }

  private ProjectileHitEvent throwAt(EntityRef target) {
    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(pearl(), target, null, null));
    bench.advance(2);
    return hit;
  }

  private EntityDamageByEntityEvent swing(LivingRef target) {
    return bench.kit.hit(bench.player, (FakeLiving) target, SWING, false);
  }

  @Test
  void aPearlHitOnAMobLandsYouBehindItFacingIt() {
    learn(1);
    TestMob target = zombie();

    ProjectileHitEvent hit = throwAt(target);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.location().x()).isEqualTo(4D);
    assertThat(bench.player.location().z()).isLessThan(0D);
    assertThat(bench.player.location().direction().z()).isGreaterThan(0.9D);
  }

  @Test
  void theSpentPearlIsGoneAndNoPearlDamageLands() {
    learn(1);

    FakeProjectile pearl = pearl();
    bench.adapt.post(new ProjectileHitEvent(pearl, zombie(), null, null));

    assertThat(pearl.isValid()).isFalse();
    assertThat(Moves.hurt(bench, bench.player, art.arcane.adapt.platform.event.entity.DamageCause.FALL, "ender_pearl", 5D)
        .isCancelled()).isFalse();
  }

  @Test
  void anArrivalRefusedInAClaimFallsBackToTheVanillaLanding() {
    learn(1);
    TestMob target = zombie();
    Loc before = bench.player.location();
    Protector claim = new DenyBehind();
    AdaptApi.protection().register(claim);
    try {
      ProjectileHitEvent hit = throwAt(target);

      assertThat(hit.isCancelled()).isFalse();
      assertThat(bench.player.location()).isEqualTo(before);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void theOpenerMultipliesTheWeaponsEnchantmentBonusWithinTheWindow() {
    learn(1);
    TestMob target = zombie();
    throwAt(target);

    EntityDamageByEntityEvent opener = swing(target);
    assertThat(opener.damage()).isCloseTo(SWING + SHARPNESS_FIVE, within(1.0E-9D));
    assertThat(swing(target).damage()).isCloseTo(SWING, within(1.0E-9D));
  }

  @Test
  void theMultiplierRisesWithTheLevelAndTheTopLevelCrits() {
    learn(2);
    TestMob second = zombie();
    throwAt(second);
    assertThat(swing(second).damage()).isCloseTo(SWING + 1.5D * SHARPNESS_FIVE, within(1.0E-9D));
    stop();
    start();
    learn(3);
    TestMob third = zombie();
    throwAt(third);

    EntityDamageByEntityEvent top = swing(third);

    assertThat(top.damage()).isCloseTo((SWING + 2D * SHARPNESS_FIVE) * 1.5D, within(1.0E-9D));
    assertThat(CritMarks.isCritical(top)).isTrue();
  }

  @Test
  void theOpenerLapsesAfterTheWindow() {
    PearlStrike ability = learn(1);
    ability.getConfig().windowMillis = 30L;
    TestMob target = zombie();
    throwAt(target);
    long until = AdaptApi.clock().millis() + 50L;
    while (AdaptApi.clock().millis() <= until) {
      Thread.onSpinWait();
    }

    assertThat(swing(target).damage()).isCloseTo(SWING, within(1.0E-9D));
  }

  @Test
  void aPearlThatHitsAPlayerLandsAsVanillaAndTheOpenerStaysSmall() {
    learn(3);
    PlayerRef other = bench.platform.player("Other", 4D, SignatureBench.Y, 0D);
    Loc before = bench.player.location();

    ProjectileHitEvent hit = throwAt(other);
    EntityDamageByEntityEvent opener = bench.adapt.post(new EntityDamageByEntityEvent(other, bench.player, bench.player,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), SWING, false,
        art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(bench.player.location()).isEqualTo(before);
    assertThat(opener.damage()).isCloseTo(SWING + 0.5D * SHARPNESS_FIVE, within(1.0E-9D));
  }

  @Test
  void theSameCreatureIsStruckOnlyOnceEveryFourSeconds() {
    learn(1);
    TestMob target = zombie();
    throwAt(target);
    swing(target);

    ProjectileHitEvent again = throwAt(target);

    assertThat(again.isCancelled()).isFalse();
  }

  @Test
  void petsVillagersAndNamedMobsAreNotStruck() {
    learn(1);
    TestMob villager = TestMob.spawn(bench.platform, "villager", 4D, 0D);
    Loc before = bench.player.location();

    ProjectileHitEvent hit = throwAt(villager);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(bench.player.location()).isEqualTo(before);
  }

  /** Refuses every region check south of the origin, where a pearl strike lands behind a mob. */
  private record DenyBehind() implements Protector {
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
      return check != ProtectionCheck.REGION || location == null || location.z() >= 0D;
    }
  }
}
