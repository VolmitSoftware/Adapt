package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.function.BiPredicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChronosFieldDamageTest {
  private static final ChronosFieldDamage.Bonus DEFAULT = ChronosFieldDamage.Bonus.of(0.25D, 0.25D, 30);
  private static final BiPredicate<UUID, EntityRef> NONE_SHIELDED = (UUID owner, EntityRef target) -> false;

  private final WorldRef world = mock(WorldRef.class);
  private final UUID owner = UUID.randomUUID();
  private final long now = System.currentTimeMillis();

  @Test
  void anEnemyInsideTheFieldTakesQuarterMoreDamageFromAnySource() {
    ChronosFieldDamage.Zone zone = field(0D, NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 2D);
    ChronosFieldDamage.enter(zone, mob, now);

    EntityDamageEvent fall = new EntityDamageEvent(mob, DamageCause.FALL, Id.minecraft("fall"), 8D,
        FinalDamage.IDENTITY);
    ChronosFieldDamage.apply(fall, now + 100L);

    assertThat(fall.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aKillOnAHeldEnemyStaysWithinTheFloatDamageAPlatformCanDeal() {
    ChronosFieldDamage.Zone zone = field(0D, NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 2D);
    ChronosFieldDamage.enter(zone, mob, now);

    EntityDamageEvent kill = new EntityDamageEvent(mob, DamageCause.KILL, Id.minecraft("generic_kill"),
        Float.MAX_VALUE, FinalDamage.IDENTITY);
    ChronosFieldDamage.apply(kill, now + 100L);

    float dealt = (float) kill.damage();
    assertThat(Float.isFinite(dealt)).isTrue();
    assertThat(dealt).isEqualTo(Float.MAX_VALUE);
  }

  @Test
  void theTakenBonusLingersForItsWindowAfterTheFieldEndsThenExpires() {
    ChronosFieldDamage.Zone zone = field(0D, NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 2D);
    ChronosFieldDamage.enter(zone, mob, now);
    zone.end(now + 1_000L);

    assertThat(ChronosFieldDamage.multiplier(mob, null, now + 2_499L)).isCloseTo(1.25D, within(1.0E-9D));
    assertThat(ChronosFieldDamage.multiplier(mob, null, now + 2_500L)).isEqualTo(1D);
  }

  @Test
  void leavingALiveFieldStartsTheLingerThere() {
    ChronosFieldDamage.Zone zone = field(0D, NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 2D);
    ChronosFieldDamage.enter(zone, mob, now);
    ChronosFieldDamage.leave(zone, mob, now + 500L);

    assertThat(ChronosFieldDamage.multiplier(mob, null, now + 1_999L)).isCloseTo(1.25D, within(1.0E-9D));
    assertThat(ChronosFieldDamage.multiplier(mob, null, now + 2_000L)).isEqualTo(1D);
  }

  @Test
  void aPulsingSightingLastsUntilTheNextPulseThenLingers() {
    ChronosFieldDamage.Zone zone = field(0D, NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 2D);
    ChronosFieldDamage.seen(zone, mob, now);
    long lastsUntil = now + ChronosFieldDamage.SIGHTING_MILLIS + 1_500L;

    assertThat(ChronosFieldDamage.multiplier(mob, null, lastsUntil - 1L)).isCloseTo(1.25D, within(1.0E-9D));
    assertThat(ChronosFieldDamage.multiplier(mob, null, lastsUntil)).isEqualTo(1D);
  }

  @Test
  void aProjectileThatWasInTheFieldHitsHarderOnceEvenAfterTheFieldEnds() {
    ChronosFieldDamage.Zone zone = field(0D, NONE_SHIELDED);
    ProjectileRef arrow = projectile(30D);
    ChronosFieldDamage.seen(zone, arrow, now);
    zone.end(now + 200L);
    LivingRef mob = living(UUID.randomUUID(), 40D);

    EntityDamageByEntityEvent first = shot(mob, arrow, 8D);
    ChronosFieldDamage.apply(first, now + 5_000L);
    EntityDamageByEntityEvent second = shot(mob, arrow, 8D);
    ChronosFieldDamage.apply(second, now + 5_050L);

    assertThat(first.damage()).isCloseTo(10D, within(1.0E-9D));
    assertThat(second.damage()).isEqualTo(8D);
  }

  @Test
  void aProjectileHittingInsideALiveFieldGetsTheBonusWithoutASighting() {
    field(0D, NONE_SHIELDED);
    ProjectileRef arrow = projectile(3D);
    LivingRef mob = living(UUID.randomUUID(), 40D);

    assertThat(ChronosFieldDamage.multiplier(mob, arrow, now + 100L)).isCloseTo(1.25D, within(1.0E-9D));
  }

  @Test
  void overlappingFieldsGiveEachBonusOnlyOnce() {
    ChronosFieldDamage.Zone first = field(0D, NONE_SHIELDED);
    ChronosFieldDamage.Zone second = field(1D, NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 40D);
    ProjectileRef arrow = projectile(40D);
    ChronosFieldDamage.enter(first, mob, now);
    ChronosFieldDamage.enter(second, mob, now);
    ChronosFieldDamage.seen(first, arrow, now);
    ChronosFieldDamage.seen(second, arrow, now);

    assertThat(ChronosFieldDamage.multiplier(mob, null, now + 100L)).isCloseTo(1.25D, within(1.0E-9D));
    assertThat(ChronosFieldDamage.multiplier(mob, arrow, now + 100L)).isCloseTo(1.25D * 1.25D, within(1.0E-9D));
  }

  @Test
  void theCasterAndShieldedTargetsGetNoBonus() {
    UUID petId = UUID.randomUUID();
    ChronosFieldDamage.Zone zone = field(0D, (UUID ownerId, EntityRef target) -> target.uuid().equals(petId));
    LivingRef caster = living(owner, 1D);
    LivingRef pet = living(petId, 1D);
    ChronosFieldDamage.enter(zone, caster, now);
    ProjectileRef frozenShot = projectile(30D);
    ChronosFieldDamage.seen(zone, frozenShot, now);
    ProjectileRef secondShot = projectile(30D);
    ChronosFieldDamage.seen(zone, secondShot, now);

    assertThat(ChronosFieldDamage.multiplier(caster, null, now + 100L)).isEqualTo(1D);
    assertThat(ChronosFieldDamage.multiplier(caster, frozenShot, now + 100L)).isEqualTo(1D);
    assertThat(ChronosFieldDamage.multiplier(pet, secondShot, now + 100L)).isEqualTo(1D);
  }

  @Test
  void oneHitIsScaledOnceWhicheverFieldHandlersSeeIt() {
    ChronosFieldDamage.Zone zone = field(0D, NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 2D);
    ChronosFieldDamage.enter(zone, mob, now);
    EntityDamageEvent hit = new EntityDamageEvent(mob, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D,
        FinalDamage.IDENTITY);

    ChronosFieldDamage.apply(hit, now + 100L);
    ChronosFieldDamage.apply(hit, now + 100L);

    assertThat(hit.damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aZeroBonusFieldChangesNothing() {
    ChronosFieldDamage.Zone zone = ChronosFieldDamage.open(owner, at(0D), 5D, now + 10_000L,
        ChronosFieldDamage.Bonus.of(0D, 0D, 0), NONE_SHIELDED);
    LivingRef mob = living(UUID.randomUUID(), 1D);
    ProjectileRef arrow = projectile(1D);
    ChronosFieldDamage.enter(zone, mob, now);
    ChronosFieldDamage.seen(zone, arrow, now);

    assertThat(ChronosFieldDamage.multiplier(mob, arrow, now + 100L)).isEqualTo(1D);
  }

  private ChronosFieldDamage.Zone field(double x, BiPredicate<UUID, EntityRef> shielded) {
    return ChronosFieldDamage.open(owner, at(x), 5D, now + 10_000L, DEFAULT, shielded);
  }

  private Loc at(double x) {
    return new Loc(world, x, 64D, 0D);
  }

  private LivingRef living(UUID id, double x) {
    LivingRef living = mock(LivingRef.class);
    when(living.uuid()).thenReturn(id);
    when(living.location()).thenReturn(at(x));
    return living;
  }

  private ProjectileRef projectile(double x) {
    ProjectileRef projectile = mock(ProjectileRef.class);
    when(projectile.uuid()).thenReturn(UUID.randomUUID());
    when(projectile.location()).thenReturn(at(x));
    return projectile;
  }

  private static EntityDamageByEntityEvent shot(LivingRef target, ProjectileRef arrow, double damage) {
    return new EntityDamageByEntityEvent(target, arrow, arrow, DamageCause.PROJECTILE, Id.minecraft("arrow"), damage,
        false, FinalDamage.IDENTITY);
  }
}
