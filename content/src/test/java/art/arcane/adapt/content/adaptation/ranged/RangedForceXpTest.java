package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Force pays its hit XP from the victim's combat budget, never for a cancelled hit. */
class RangedForceXpTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RangedForce force;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    force = (RangedForce) registry.getAdaptation(RangedForce.ID);
    profile.getData().getSkillLine("ranged").setAdaptation(force, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aCancelledHitPaysNothing() {
    FakeLiving zombie = zombie();
    EntityDamageByEntityEvent hit = arrowHit(zombie, 4D);
    hit.setCancelled(true);
    adapt.post(hit);
    platform.scheduler().advance(2);

    assertThat(XpPaid.by(profile, force)).isZero();
  }

  @Test
  void hitsStopPayingOnceTheVictimsHealthIsSpent() {
    FakeLiving zombie = zombie();
    adapt.post(arrowHit(zombie, 20D));
    platform.scheduler().advance(2);
    double first = XpPaid.by(profile, force);
    adapt.post(arrowHit(zombie, 20D));
    platform.scheduler().advance(2);

    assertThat(first).isPositive();
    assertThat(XpPaid.by(profile, force)).isEqualTo(first);
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    platform.world().add(zombie);
    platform.host().track(zombie);
    return zombie;
  }

  private EntityDamageByEntityEvent arrowHit(FakeLiving victim, double damage) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), victim.location());
    arrow.setShooter(player);
    return new EntityDamageByEntityEvent(victim, arrow, player, DamageCause.PROJECTILE, Id.minecraft("arrow"), damage,
        false, FinalDamage.IDENTITY);
  }
}
