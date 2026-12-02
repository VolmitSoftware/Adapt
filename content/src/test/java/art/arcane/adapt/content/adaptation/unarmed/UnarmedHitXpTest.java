package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UnarmedHitXpTest {
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void suckerPunchXpStopsAtTheVictimsRemainingHealth() {
    learn(UnarmedSuckerPunch.class);
    player.setSprinting(true);
    FakeLiving chicken = mob("chicken");
    chicken.setHealth(2D);

    double gained = xpFrom(punch(chicken, 30D));

    assertThat(gained).isGreaterThan(0D).isLessThan(6.221D * 4D);
  }

  @Test
  void flatPerHitXpSkipsArmorStands() {
    learn(UnarmedIronFists.class);
    learn(UnarmedPressurePoint.class);
    learn(UnarmedPower.class);
    FakeLiving stand = mob("armor_stand");
    stand.trait(EntityTrait.ARMOR_STAND);

    assertThat(xpFrom(punch(stand, 4D))).isZero();
  }

  @Test
  void damageXpSkipsSpawnerMobs() {
    learn(UnarmedPower.class);
    learn(UnarmedComboChain.class);
    learn(UnarmedIronFists.class);
    FakeLiving zombie = mob("zombie");
    zombie.trait(EntityTrait.MONSTER);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    assertThat(xpFrom(punch(zombie, 4D))).isZero();
  }

  @Test
  void naturalMobsStillPayPerHitXp() {
    learn(UnarmedIronFists.class);
    FakeLiving zombie = mob("zombie");
    zombie.trait(EntityTrait.MONSTER);

    assertThat(xpFrom(punch(zombie, 4D))).isGreaterThan(0D);
  }

  private double xpFrom(EntityDamageByEntityEvent hit) {
    double before = xp();
    adapt.post(hit);
    return xp() - before;
  }

  private double xp() {
    profile.getData().getSkillLine("unarmed").flushXpPool(null);
    return profile.getData().getSkillLine("unarmed").getXp();
  }

  private FakeLiving mob(String type) {
    return new FakeLiving(Id.minecraft(type), new Loc(platform.world(), 1.5D, 61D, 0.5D));
  }

  private EntityDamageByEntityEvent punch(FakeLiving victim, double damage) {
    return new EntityDamageByEntityEvent(victim, player, player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK, damage, false, null);
  }

  private void learn(Class<? extends Adaptation<?>> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("unarmed").setAdaptation(adaptation, adaptation.getMaxLevel());
        return;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
