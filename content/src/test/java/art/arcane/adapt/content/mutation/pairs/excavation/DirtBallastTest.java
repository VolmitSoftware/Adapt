package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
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

class DirtBallastTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillRift.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private DirtBallast learn(int level) {
    Ground.setUp(bench, "rift", AbilitySlot.THIRD, level, Map.of());
    return level > 0 ? bench.handler("excavation", "rift", AbilitySlot.THIRD, DirtBallast.class) : null;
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
  void aKillingHitSpendsEnderChestDirtToBlinkYouClear() {
    learn(1);
    floor();
    FakeItem dirt = FakeItem.of("dirt");
    dirt.setAmount(64);
    bench.player.enderChest().addItem(dirt);

    art.arcane.adapt.platform.event.entity.EntityDamageEvent hit = killingHit();

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.enderChest().contains(Id.minecraft("dirt"), 1)).isFalse();
    assertThat(bench.player.location().distance(new Loc(bench.world, 0.5D, 61D, 0.5D))).isGreaterThan(4D);
  }

  @Test
  void aPearlOnYouLeavesItToVoidSkin() {
    learn(3);
    floor();
    FakeItem dirt = FakeItem.of("dirt");
    dirt.setAmount(64);
    bench.player.enderChest().addItem(dirt);
    bench.player.inventory().addItem(FakeItem.of("ender_pearl"));

    assertThat(killingHit().isCancelled()).isFalse();
  }

  private void floor() {
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        bench.world.set(x, 60, z, "stone");
      }
    }
  }

  private art.arcane.adapt.platform.event.entity.EntityDamageEvent killingHit() {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageEvent(bench.player, art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 40D, art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
  }
}
