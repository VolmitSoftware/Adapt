package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Blocking leading Golemancy, third ability: Anvil Throw sends a bashed mob at your golem to be slammed. */
class AnvilThrowTest {
  private static final double ATTACK = 10D;

  @TempDir
  Path data;

  private final List<GolemHandle> golems = new ArrayList<>();
  private ShieldBench shield;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "golemancy", SkillGolemancy.class);
    for (int x = -4; x <= 20; x++) {
      for (int z = -6; z <= 20; z++) {
        shield.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(shield.bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  @AfterEach
  void stop() {
    runtime.close();
    shield.close();
  }

  @Test
  void aBashedMobIsThrownTowardTheGolemInsteadOfAwayFromYou() {
    shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    golem(6.5D, 2.5D, GolemBody.IRON);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);

    assertThat(target.velocity().x()).isGreaterThan(1D);
    assertThat(Math.abs(target.velocity().z())).isLessThan(0.01D);
    assertThat(target.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void theGolemCatchesAndSlamsForItsAttackTimesTheLevelMultiplier() {
    shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    golem(3.5D, 2.5D, GolemBody.IRON);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    target.setHealth(20D);

    shield.bash(target, 4D);
    shield.bench.advance(3);

    assertThat(target.damageTaken()).isCloseTo(ATTACK * 1.5D, within(0.001D));
    assertThat(target.velocity().y()).isCloseTo(0.9D, within(0.001D));
  }

  @Test
  void theTopLevelSlamsHarderAndThrowsFarther() {
    shield.ability(AbilitySlot.THIRD, 3, AnvilThrow.class);
    golem(3.5D, 2.5D, GolemBody.IRON);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(3);

    assertThat(target.damageTaken()).isCloseTo(ATTACK * 2.5D, within(0.001D));
  }

  @Test
  void theThrowGrowsWithTheLevel() {
    shield.ability(AbilitySlot.THIRD, 3, AnvilThrow.class);
    golem(14.5D, 2.5D, GolemBody.IRON);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);

    assertThat(target.velocity().x()).isCloseTo(10D / 2.2D, within(0.01D));
  }

  @Test
  void theFirstLevelThrowsSixBlocks() {
    shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    golem(14.5D, 2.5D, GolemBody.IRON);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);

    assertThat(target.velocity().x()).isCloseTo(6D / 2.2D, within(0.01D));
  }

  @Test
  void aWallStopsTheThrowAtTheFirstSolidBlock() {
    shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    golem(12.5D, 2.5D, GolemBody.IRON);
    for (int y = SignatureBench.Y; y < SignatureBench.Y + 3; y++) {
      for (int z = 0; z <= 5; z++) {
        shield.bench.world.set(3, y, z, "stone");
      }
    }
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);

    assertThat(target.velocity().x()).isBetween(0.5D, 1.5D);
  }

  @Test
  void aSecondBashInsideTheCooldownThrowsNothing() {
    AnvilThrow ability = shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    golem(12.5D, 2.5D, GolemBody.IRON);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    shield.bash(target, 4D);

    assertThat(shield.bench.ready(ability)).isFalse();
    assertThat(ability.cooldownMillis(1)).isEqualTo(8_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(4_000L);
  }

  @Test
  void bossesAndPlayersAreNotThrown() {
    shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    golem(6.5D, 2.5D, GolemBody.IRON);
    FakeLiving warden = shield.bench.world.add(new ShieldMob(Id.minecraft("warden"), new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    warden.trait(EntityTrait.MONSTER);
    warden.setAttributeBase(Attributes.MAX_HEALTH, 500D);
    warden.setHealth(500D);
    shield.bench.platform.host().track(warden);

    shield.bash(warden, 4D);
    assertThat(warden.velocity().x()).isZero();

    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3D);
    shield.bash(rival, 4D);
    assertThat(rival.velocity().x()).isZero();
  }

  @Test
  void aCopperGolemNeverCatches() {
    shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    golem(3.5D, 2.5D, GolemBody.COPPER);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(3);

    assertThat(target.damageTaken()).isZero();
    assertThat(target.velocity().x()).isZero();
  }

  @Test
  void aGolemTooFarToCatchLeapsToTheLandingSpot() {
    shield.ability(AbilitySlot.THIRD, 1, AnvilThrow.class);
    ShieldMob golem = golem(16.5D, 2.5D, GolemBody.IRON);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    shield.bash(target, 4D);
    shield.bench.advance(1);

    assertThat(golem.velocity().y()).isGreaterThan(0D);
    assertThat(golem.velocity().x()).isLessThan(0D);
  }

  private ShieldMob golem(double x, double z, GolemBody body) {
    ShieldMob mob = ShieldMob.golem(shield.bench.platform, x, z);
    mob.setAttributeBase(Attributes.ATTACK_DAMAGE, ATTACK);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(shield.bench.player.uuid());
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(mock(GolemState.class));
    when(handle.body()).thenReturn(body);
    golems.add(handle);
    return mob;
  }
}
