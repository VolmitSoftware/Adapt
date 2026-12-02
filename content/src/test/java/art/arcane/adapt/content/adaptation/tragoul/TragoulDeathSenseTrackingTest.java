package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Death Sense only holds hurt mobs that are still in the world, and none while nobody can sense them. */
class TragoulDeathSenseTrackingTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private TragoulDeathSense deathSense;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Seer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    profile = adapt.join(player);
    deathSense = adaptation();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aHurtMobThatDespawnsIsForgotten() throws ReflectiveOperationException {
    profile.getData().getSkillLine("tragoul").setAdaptation(deathSense, 3);
    deathSense.onTick();
    FakeLiving zombie = hurtZombie();
    assertThat(tracked()).containsKey(zombie.uuid());

    zombie.remove();
    adapt.post(new EntityRemoveEvent(zombie, EntityRemoveEvent.Cause.DESPAWN));

    assertThat(tracked()).doesNotContainKey(zombie.uuid());
  }

  @Test
  void nothingIsTrackedWhileNoOwnerIsOnline() throws ReflectiveOperationException {
    hurtZombie();

    assertThat(tracked()).isEmpty();
  }

  private FakeLiving hurtZombie() {
    FakeLiving zombie = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(4D);
    adapt.post(new EntityDamageEvent(zombie, DamageCause.FALL, Id.minecraft("fall"), 2D, FinalDamage.IDENTITY));
    return zombie;
  }

  @SuppressWarnings("unchecked")
  private Map<UUID, LivingRef> tracked() throws ReflectiveOperationException {
    Field field = TragoulDeathSense.class.getDeclaredField("trackedTargets");
    field.setAccessible(true);
    return (Map<UUID, LivingRef>) field.get(deathSense);
  }

  private TragoulDeathSense adaptation() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof TragoulDeathSense found) {
        return found;
      }
    }
    throw new IllegalStateException("Death Sense is not registered");
  }
}
