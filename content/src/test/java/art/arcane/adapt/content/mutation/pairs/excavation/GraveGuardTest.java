package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillBlocking;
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

class GraveGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBlocking.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private GraveGuard learn(int level) {
    Ground.setUp(bench, "blocking", AbilitySlot.SECOND, level, Map.of());
    return level > 0 ? bench.handler("excavation", "blocking", AbilitySlot.SECOND, GraveGuard.class) : null;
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
  void theFirstSwingOfYourGraveMobIsParried() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    FakeLiving grave = MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D);
    Graves.mark(grave, bench.player);

    boolean first = swing(grave).isCancelled();
    boolean second = swing(grave).isCancelled();

    assertThat(first).isTrue();
    assertThat(second).isFalse();
    assertThat(grave.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(20);
  }

  @Test
  void withoutAShieldTheSwingLands() {
    learn(3);
    FakeLiving grave = MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D);
    Graves.mark(grave, bench.player);

    assertThat(swing(grave).isCancelled()).isFalse();
  }

  private art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent swing(FakeLiving attacker) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent(bench.player,
        attacker, attacker, art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
  }
}
