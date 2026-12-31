package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The cover every Interpose user shares: a blocking guard takes part of a hit on another player, their own pet or
 * bound golem, or a villager, and a shield on its last point takes nothing.
 */
class ShieldAbilityTest {
  @TempDir
  Path data;

  private ShieldBench shield;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "swords", SkillSwords.class);
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
    shield.ability(AbilitySlot.SECOND, 1, InterposedMark.class);
  }

  @AfterEach
  void stop() {
    runtime.close();
    shield.close();
  }

  @Test
  void anAllyAtFullHealthIsCoveredWhileYouBlockWithoutSneaking() {
    FakePlayer ally = shield.bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    blocking();

    assertThat(shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 10D).damage()).isCloseTo(6D, within(0.001D));
  }

  @Test
  void guardLookupIgnoresBystandersAndStopsWhenTheLastGuardUnlearns() {
    SignatureBench bench = shield.bench;
    InterposedMark mark = bench.handler("blocking", "swords", AbilitySlot.SECOND, InterposedMark.class);
    FakePlayer ally = bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    FakePlayer other = bench.world.add(spy(new FakePlayer("Other", new Loc(bench.world, 2D, SignatureBench.Y, 0.5D))));
    other.setBlocking(true);
    other.inventory().setOffHand(FakeItem.tool("shield", 336));
    blocking();

    assertThat(ShieldAbility.Guard.guardFor(mark, ally, 6D, false, (guard, target) -> 6D)).isSameAs(bench.player);
    bench.kit.learn("blocking", "swords", AbilitySlot.SECOND, 0);
    assertThat(ShieldAbility.Guard.guardFor(mark, ally, 6D, false, (guard, target) -> 6D)).isNull();
    verify(other, never()).location();
  }

  @Test
  void yourOwnPetIsCovered() {
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 3.5D, 0.5D);
    blocking();

    assertThat(hurt(wolf).damage()).isCloseTo(6D, within(0.001D));
  }

  @Test
  void yourOwnBoundGolemIsCovered() {
    ShieldMob golem = ShieldMob.golem(shield.bench.platform, 3.5D, 0.5D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(shield.bench.player.uuid());
    when(handle.entity()).thenReturn(golem);
    when(handle.state()).thenReturn(mock(GolemState.class));
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
    blocking();

    assertThat(hurt(golem).damage()).isCloseTo(6D, within(0.001D));
  }

  @Test
  void aVillagerIsCovered() {
    ShieldMob villager = shield.bench.platform.world().add(new ShieldMob(Id.minecraft("villager"),
        new Loc(shield.bench.world, 3.5D, SignatureBench.Y, 0.5D)));
    villager.trait(EntityTrait.VILLAGER);
    villager.setHealth(20D);
    shield.bench.platform.host().track(villager);
    blocking();

    assertThat(hurt(villager).damage()).isCloseTo(6D, within(0.001D));
  }

  @Test
  void someoneElsesPetAStrayGolemAndAZombieAreNotCovered() {
    FakePlayer other = shield.bench.platform.player("Other", 9D, SignatureBench.Y, 9D);
    ShieldMob stray = ShieldMob.pet(shield.bench.platform, other, 3.5D, 0.5D);
    ShieldMob golem = ShieldMob.golem(shield.bench.platform, 2.5D, 1.5D);
    ShieldMob zombie = ShieldMob.zombie(shield.bench.platform, 1.5D, 2.5D);
    blocking();

    assertThat(hurt(stray).damage()).isEqualTo(10D);
    assertThat(hurt(golem).damage()).isEqualTo(10D);
    assertThat(hurt(zombie).damage()).isEqualTo(10D);
  }

  @Test
  void aLoweredShieldCoversNothing() {
    FakePlayer ally = shield.bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    shield.shield();

    assertThat(shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 10D).damage()).isEqualTo(10D);
  }

  @Test
  void aShieldOnItsLastPointTakesNothing() {
    FakePlayer ally = shield.bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    FakeItem worn = FakeItem.tool("shield", 336);
    worn.setDamage(335);
    shield.bench.player.inventory().setOffHand(worn);
    shield.bench.player.setBlocking(true);

    assertThat(shield.hitAlly(ally, shield.zombie(2.5D, 2.5D), 10D).damage()).isEqualTo(10D);
    shield.bench.advance(2);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(335);
  }

  private void blocking() {
    shield.shield();
    shield.bench.player.setBlocking(true);
  }

  private EntityDamageEvent hurt(LivingRef victim) {
    return shield.bench.adapt.post(new EntityDamageEvent(victim, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
  }
}
