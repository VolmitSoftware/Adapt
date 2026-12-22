package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SoftLandingPackTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillTaming.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private SoftLandingPack learn(int level) {
    Ground.setUp(bench, "taming", AbilitySlot.THIRD, level, Map.of());
    return level > 0 ? bench.handler("excavation", "taming", AbilitySlot.THIRD, SoftLandingPack.class) : null;
  }

  private int found(String type) {
    return bench.count(Id.minecraft(type));
  }

  private List<EntityRef> spawned(String type) {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity.type().equals(Id.minecraft(type)) && entity.isValid()) {
        found.add(entity);
      }
    }
    return found;
  }

  private art.arcane.adapt.platform.event.entity.EntityDeathEvent death(FakeLiving victim, EntityRef by,
                                                                    art.arcane.adapt.platform.entity.PlayerRef killer) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDeathEvent(victim, killer, by, by,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  @Test
  void aDogOnRockIsProtectedWithoutSoftFall() {
    learn(1);
    DigMob dog = DigMob.pet(bench.platform, bench.player, 2.5D, 0.5D);
    bench.world.set(2, 60, 0, "stone");
    assertThat(fall(dog).damage()).isEqualTo(5D);
    DigMob far = DigMob.pet(bench.platform, bench.player, 50.5D, 0.5D);
    assertThat(fall(far).damage()).isEqualTo(10D);
  }

  @Test
  void aPetLandingOnDirtSharesYourSoftFallCut() {
    Ground.setUp(bench, "taming", AbilitySlot.THIRD, 3,
        Map.of(art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall.class, 5));
    DigMob dog = DigMob.pet(bench.platform, bench.player, 2.5D, 0.5D);
    bench.world.set(2, 60, 0, "dirt");

    assertThat(fall(dog).isCancelled()).isTrue();
  }

  @Test
  void aStrayOnDirtFallsInFull() {
    Ground.setUp(bench, "taming", AbilitySlot.THIRD, 3,
        Map.of(art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall.class, 5));
    DigMob stray = DigMob.animal(bench.platform, Id.minecraft("wolf"), 2.5D, 0.5D);
    bench.world.set(2, 60, 0, "dirt");

    assertThat(fall(stray).damage()).isEqualTo(10D);
  }

  private art.arcane.adapt.platform.event.entity.EntityDamageEvent fall(FakeLiving mob) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageEvent(mob, art.arcane.adapt.platform.event.entity.DamageCause.FALL, Id.minecraft("fall"), 10D,
        art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
  }
}
