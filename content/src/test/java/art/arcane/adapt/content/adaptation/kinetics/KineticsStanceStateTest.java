package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** The stance state other abilities read: Heavy Frame's plant and Dead Zone's shove of this tick. */
class KineticsStanceStateTest {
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
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sneakingWithAMacePlantsAndStandingUpReleases() {
    KineticsHeavyFrame frame = learn(KineticsHeavyFrame.class, 1);
    player.holding(FakeItem.of("mace"));

    sneak(true);
    boolean planted = frame.planted(player.uuid());
    sneak(false);

    assertThat(planted).isTrue();
    assertThat(frame.planted(player.uuid())).isFalse();
  }

  @Test
  void sneakingWithoutAMaceOrSpearDoesNotPlant() {
    KineticsHeavyFrame frame = learn(KineticsHeavyFrame.class, 1);
    player.holding(FakeItem.of("stick"));

    sneak(true);

    assertThat(frame.planted(player.uuid())).isFalse();
  }

  @Test
  void deadZoneReportsTheAttackerItShovedOnThisTickOnly() {
    KineticsDeadZone zone = learn(KineticsDeadZone.class, 1);
    player.holding(FakeItem.tool("iron_spear", 250));
    FakeLiving attacker = creeper(1.5D, 0.5D);
    FakeLiving bystander = creeper(-1.5D, 0.5D);

    struck(attacker);
    boolean sameTick = zone.shoved(player, attacker);
    boolean other = zone.shoved(player, bystander);
    platform.scheduler().advance(1);

    assertThat(sameTick).isTrue();
    assertThat(other).isFalse();
    assertThat(zone.shoved(player, attacker)).isFalse();
  }

  @Test
  void aHitDeadZoneDidNotShoveIsNotReported() {
    KineticsDeadZone zone = learn(KineticsDeadZone.class, 1);
    player.holding(FakeItem.of("stick"));
    FakeLiving attacker = creeper(1.5D, 0.5D);

    struck(attacker);

    assertThat(zone.shoved(player, attacker)).isFalse();
  }

  private void sneak(boolean down) {
    player.setSneaking(down);
    adapt.post(new PlayerToggleSneakEvent(player, down));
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

  private FakeLiving creeper(double x, double z) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, z)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }
}
