package art.arcane.adapt.content.skill;

import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Withering pays Nether XP only when a Wither skeleton or a Wither put it on you, never from a wither rose. */
class NetherWitherXpTest {
  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void witheringFromAWitherRosePaysNothing() {
    witherTick();

    assertThat(witherXp()).isZero();
  }

  @Test
  void witheringAfterAWitherSkeletonHitPays() {
    FakeLiving skeleton = world.add(new FakeLiving(Id.minecraft("wither_skeleton"), new Loc(world, 1.5D, 61D, 0.5D)));
    adapt.post(new EntityDamageByEntityEvent(player, skeleton, skeleton, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));

    witherTick();

    assertThat(witherXp()).isPositive();
  }

  @Test
  void witheringAfterAWitherSkullPays() {
    FakeLiving wither = world.add(new FakeLiving(Id.minecraft("wither"), new Loc(world, 8.5D, 64D, 0.5D)));
    FakeProjectile skull = new FakeProjectile(Id.minecraft("wither_skull"), player.location());
    skull.setShooter(wither);
    world.add(skull);
    adapt.post(new EntityDamageByEntityEvent(player, skull, wither, DamageCause.PROJECTILE,
        Id.minecraft("wither_skull"), 5D, false, FinalDamage.IDENTITY));

    witherTick();

    assertThat(witherXp()).isPositive();
  }

  private void witherTick() {
    adapt.post(new EntityDamageEvent(player, DamageCause.WITHER, Id.minecraft("wither"), 1D, FinalDamage.IDENTITY));
  }

  private double witherXp() {
    double requested = 0D;
    for (XpEarnings.SourceSnapshot source : profile.getData().getXpEarnings().snapshot()) {
      if (source.source().contains("wither")) {
        requested += source.requested();
      }
    }
    return requested;
  }
}
