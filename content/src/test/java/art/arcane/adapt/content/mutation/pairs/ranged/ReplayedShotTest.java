package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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

/** Ranged leading Chronos, first ability: a full draw is followed by an echo that flies at what the shot hit. */
class ReplayedShotTest {
  private static final int DELAY = 12;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillChronos.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullDrawSpawnsAnUncollectableEchoAfterTwelveTicksAtSixtyPercent() {
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 1);

    shoot(1F);
    bench.advance(DELAY - 1);
    assertThat(echoes()).isEmpty();
    bench.advance(2);

    assertThat(echoes()).singleElement().satisfies((ProjectileRef echo) -> {
      assertThat(echo.shooter()).isSameAs(bench.player);
      assertThat(echo.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
      assertThat(RangedProjectiles.isCopy(echo)).isTrue();
      assertThat(echo.damage()).isCloseTo(1.2D, within(0.001D));
      assertThat(echo.velocity().length()).isCloseTo(Archery.FULL_DRAW_SPEED, within(0.001D));
    });
  }

  @Test
  void theEchoFliesAtTheCreatureTheFirstArrowHit() {
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 1);

    FakeProjectile first = shoot(1F);
    archery.hit(first, zombie, 2D);
    bench.player.moveTo(bench.player.location().add(4D, 0D, 0D));
    bench.advance(DELAY + 1);

    ProjectileRef echo = echoes().get(0);
    Vec3 expected = zombie.location().add(0D, zombie.height() * 0.5D, 0D).position()
        .subtract(bench.player.eyeLocation().position()).normalize();
    assertThat(echo.velocity().normalize().dot(expected)).isGreaterThan(0.99D);
  }

  @Test
  void anEchoOfAMissFliesAlongTheOriginalPath() {
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 1);

    shoot(1F);
    bench.advance(DELAY + 1);

    Vec3 path = echoes().get(0).velocity().normalize();
    assertThat(path.z()).isCloseTo(1D, within(0.001D));
  }

  @Test
  void theTopLevelEchoesAtFullDamageAndTheDamageScalesWithLevel() {
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 3);

    shoot(1F);
    bench.advance(DELAY + 1);

    assertThat(echoes()).singleElement().satisfies((ProjectileRef echo) ->
        assertThat(echo.damage()).isCloseTo(2D, within(0.001D)));
  }

  @Test
  void anEchoNeverEchoes() {
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 3);

    shoot(1F);
    bench.advance(DELAY + 1);
    ProjectileRef echo = echoes().get(0);
    bench.adapt.post(new EntityShootBowEvent(bench.player, bench.player.inventory().mainHand(), new FakeItem(Archery.ARROW, 1),
        echo, Hand.MAIN_HAND, 1F, true));
    bench.advance(DELAY + 5);

    assertThat(echoes()).hasSize(1);
  }

  @Test
  void theCooldownHoldsTheNextShotsBack() {
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 3);
    ReplayedShot replayed = bench.handler("ranged", "chronos", AbilitySlot.FIRST, ReplayedShot.class);

    assertThat(bench.ready(replayed)).isTrue();
    shoot(1F);

    assertThat(bench.ready(replayed)).isFalse();
  }

  @Test
  void aWeakDrawOrNoMutationEchoesNothing() {
    shoot(1F);
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 3);
    shoot(0.6F);
    bench.advance(40);

    assertThat(echoes()).describedAs(describe(echoes())).isEmpty();
  }

  @Test
  void theEchoNeverHurtsItsArcherOrWhatTheArcherMayNotHurt() {
    bench.ability("ranged", "chronos", AbilitySlot.FIRST, 3);
    shoot(1F);
    bench.advance(DELAY + 1);
    ProjectileRef echo = echoes().get(0);

    assertThat(strike(bench.player, echo).isCancelled()).isTrue();
    assertThat(strike(zombie, echo).isCancelled()).isFalse();
    FakeLiving pet = bench.world.add(new FakeLiving(Id.minecraft("wolf"), zombie.location()));
    pet.trait(art.arcane.adapt.platform.entity.EntityTrait.TAMEABLE);
    pet.setTameOwner(bench.player.uuid());
    assertThat(strike(pet, echo).isCancelled()).isTrue();
  }

  private static String describe(List<ProjectileRef> found) {
    StringBuilder text = new StringBuilder();
    for (ProjectileRef echo : found) {
      text.append(echo.type()).append(" pickup=").append(echo.pickupRule()).append(" shooter=").append(echo.shooter())
          .append(" at=").append(echo.location()).append(" v=").append(echo.velocity()).append(" dmg=").append(echo.damage())
          .append(" copy=").append(RangedProjectiles.isCopy(echo)).append('\n');
    }
    return text.toString();
  }

  private FakeProjectile shoot(float force) {
    return archery.loose(force, new Vec3(0D, 0D, 1D));
  }

  private List<ProjectileRef> echoes() {
    return bench.world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof ProjectileRef projectile && RangedProjectiles.isCopy(projectile))
        .map(ProjectileRef.class::cast).toList();
  }

  private EntityDamageByEntityEvent strike(EntityRef target, ProjectileRef arrow) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, null, DamageCause.PROJECTILE, Archery.ARROW, 2D,
        false, FinalDamage.IDENTITY));
  }
}
