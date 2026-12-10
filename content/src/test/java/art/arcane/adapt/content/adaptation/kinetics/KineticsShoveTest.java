package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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
import static org.assertj.core.api.Assertions.within;

/** A spear holder's shove of a melee attacker lands after the hit, past the slowdown the hit gives its attacker. */
class KineticsShoveTest {
  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> kinetics;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Pikeman", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
    kinetics = adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics");
    PlayerSkillLine line = profile.getData().getSkillLine("kinetics");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), kinetics)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    player.holding(FakeItem.tool("iron_spear", 250));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void deadZonesShoveOutlastsTheSlowdownOfTheAttackersOwnHit() {
    KineticsDeadZone zone = learn(KineticsDeadZone.class, 1);
    FakeLiving attacker = creeper(1.5D, 0.5D);

    struck(attacker);
    slowedByItsHit(attacker);
    platform.scheduler().advance(1);

    assertThat(attacker.velocity().x()).isGreaterThanOrEqualTo(zone.getShoveForce(1));
  }

  @Test
  void heavyFramesShoveOutlastsTheSlowdownOfTheAttackersOwnHit() {
    KineticsHeavyFrame frame = learn(KineticsHeavyFrame.class, 1);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    FakeLiving attacker = creeper(1.5D, 0.5D);

    struck(attacker);
    slowedByItsHit(attacker);
    platform.scheduler().advance(1);

    assertThat(attacker.velocity().x()).isCloseTo(frame.getConfig().masterworkShoveForce, within(1.0E-9D));
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = kinetics.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("kinetics").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void struck(FakeLiving attacker) {
    adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  /** A melee hit with knockback slows its attacker straight after the damage event, to 60% of its ground speed. */
  private static void slowedByItsHit(FakeLiving attacker) {
    Vec3 velocity = attacker.velocity();
    attacker.setVelocity(new Vec3(velocity.x() * 0.6D, velocity.y(), velocity.z() * 0.6D));
  }

  private FakeLiving creeper(double x, double z) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, z)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }
}
