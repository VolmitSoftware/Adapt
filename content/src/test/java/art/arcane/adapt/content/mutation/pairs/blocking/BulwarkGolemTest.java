package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Blocking leading Golemancy, second ability: Bulwark Golem calls a summoned iron golem that takes the mobs your shield blocks. */
class BulwarkGolemTest {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");

  @TempDir
  Path data;

  private final List<GolemHandle> golems = new ArrayList<>();
  private final List<ShieldMob> spawned = new ArrayList<>();
  private final List<Integer> lifetimes = new ArrayList<>();
  private ShieldBench shield;
  private GolemRegistry registry;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "golemancy", SkillGolemancy.class);
    shield.bench.world.spawns(IRON_GOLEM, (Loc at) -> {
      ShieldMob golem = new ShieldMob(IRON_GOLEM, at);
      golem.trait(EntityTrait.GOLEM);
      spawned.add(golem);
      return golem;
    });
    for (int x = -4; x <= 6; x++) {
      for (int z = -4; z <= 8; z++) {
        shield.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    registry = mock(GolemRegistry.class);
    when(registry.loadedOf(shield.bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    when(registry.bindSummoned(any(), any(MobRef.class), anyInt())).thenAnswer(invocation -> {
      MobRef body = invocation.getArgument(1);
      lifetimes.add(invocation.getArgument(2));
      GolemHandle handle = mock(GolemHandle.class);
      when(handle.owner()).thenReturn(shield.bench.player.uuid());
      when(handle.entity()).thenReturn(body);
      when(handle.state()).thenReturn(mock(GolemState.class));
      when(handle.body()).thenReturn(GolemBody.IRON);
      when(handle.summoned()).thenReturn(true);
      golems.add(handle);
      runtime.when(() -> GolemancyRuntime.handle(body)).thenReturn(Optional.of(handle));
      return handle;
    });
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
  void swapHandsWithTheShieldRaisedCallsOneGolemBoundForThirtySeconds() {
    BulwarkGolem ability = shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    blocking();

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(spawned).hasSize(1);
    assertThat(lifetimes).containsExactly(600);
    assertThat(spawned.get(0).location().z()).isCloseTo(shield.bench.player.location().z() + 2D, within(0.6D));
    assertThat(shield.bench.ready(ability)).isFalse();
  }

  @Test
  void aSecondPressInsideTheCooldownCallsNothing() {
    shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    blocking();
    swap();

    PlayerSwapHandItemsEvent again = swap();

    assertThat(again.isCancelled()).isTrue();
    assertThat(spawned).hasSize(1);
  }

  @Test
  void theTopLevelKeepsTheGolemLonger() {
    shield.ability(AbilitySlot.SECOND, 3, BulwarkGolem.class);
    blocking();

    swap();

    assertThat(lifetimes).containsExactly(800);
  }

  @Test
  void aSwapWithoutTheShieldRaisedDoesNothing() {
    BulwarkGolem ability = shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    shield.shield();

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isFalse();
    assertThat(spawned).isEmpty();
    assertThat(shield.bench.ready(ability)).isTrue();
  }

  @Test
  void aBlockedZombieTurnsOnTheGolem() {
    shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    blocking();
    swap();
    ShieldMob zombie = ShieldMob.zombie(shield.bench.platform, 0.5D, 3.5D);
    zombie.setTarget(shield.bench.player);

    shield.struck(zombie, 6D);

    assertThat(zombie.target()).isSameAs(spawned.get(0));
  }

  @Test
  void aRefusedSpotMeansNoGolemAndNoCooldown() {
    BulwarkGolem ability = shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    blocking();
    Protector claim = new Deny(ProtectionCheck.REGION, ProtectionCheck.INTERACT, ProtectionCheck.BLOCK_PLACE);
    AdaptApi.protection().register(claim);
    try {
      swap();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(spawned).isEmpty();
    assertThat(shield.bench.ready(ability)).isTrue();
  }

  @Test
  void aBindThatTheRegistryRefusesRemovesTheGolemAndKeepsTheCooldownFree() {
    BulwarkGolem ability = shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    when(registry.bindSummoned(any(), any(MobRef.class), anyInt())).thenThrow(new IllegalStateException("refused"));
    blocking();

    swap();

    assertThat(spawned).hasSize(1);
    assertThat(spawned.get(0).isValid()).isFalse();
    assertThat(shield.bench.ready(ability)).isTrue();
  }

  @Test
  void theGolemHurtsAPlayerForHalfOnlyWherePvpIsAllowed() {
    shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    blocking();
    swap();
    ShieldMob golem = spawned.get(0);
    FakePlayer rival = shield.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);

    EntityDamageByEntityEvent hit = shield.bench.adapt.post(new EntityDamageByEntityEvent(rival, golem, golem,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    assertThat(hit.damage()).isCloseTo(5D, within(0.001D));

    Protector noPvp = new Deny(ProtectionCheck.PVP);
    AdaptApi.protection().register(noPvp);
    EntityDamageByEntityEvent refused;
    try {
      refused = shield.bench.adapt.post(new EntityDamageByEntityEvent(rival, golem, golem,
          DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
    assertThat(refused.isCancelled()).isTrue();
  }

  @Test
  void aParriedZombieTurnsOnTheGolemToo() {
    shield.ability(AbilitySlot.SECOND, 1, BulwarkGolem.class);
    blocking();
    swap();
    ShieldMob zombie = ShieldMob.zombie(shield.bench.platform, 0.5D, 3.5D);

    shield.parry(zombie);

    assertThat(zombie.target()).isSameAs(spawned.get(0));
  }

  private void blocking() {
    shield.shield();
    shield.bench.player.setBlocking(true);
  }

  private PlayerSwapHandItemsEvent swap() {
    return shield.bench.adapt.post(new PlayerSwapHandItemsEvent(shield.bench.player, shield.bench.player.inventory().mainHand(),
        shield.bench.player.inventory().offHand()));
  }

  /** Refuses the given checks everywhere. */
  private static final class Deny implements Protector {
    private final Set<ProtectionCheck> denied;

    private Deny(ProtectionCheck... denied) {
      this.denied = EnumSet.copyOf(List.of(denied));
    }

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
      return !denied.contains(check);
    }
  }
}
