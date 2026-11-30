package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ShieldFoxholeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBlocking.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "blocking", AbilitySlot.THIRD, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "blocking", AbilitySlot.THIRD, ShieldFoxhole.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void aShotFromAboveIsBlockedInTheFoxhole() {
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    learn(1);
    Ground.sink(bench);
    toBottom();

    assertThat(shoot().isCancelled()).isTrue();
  }

  @Test
  void outsideTheShaftTheShotLands() {
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    learn(3);
    Ground.sink(bench);
    bench.player.teleport(new Loc(bench.world, 9.5D, 61D, 9.5D), TeleportCause.PLUGIN);

    assertThat(shoot().isCancelled()).isFalse();
  }

  @Test
  void withoutAShieldTheShaftIsNoFoxhole() {
    learn(3);
    Ground.sink(bench);
    toBottom();

    assertThat(shoot().isCancelled()).isFalse();
  }

  private art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent shoot() {
    art.arcane.adapt.testkit.FakeProjectile arrow = bench.world.add(new art.arcane.adapt.testkit.FakeProjectile(
        Id.minecraft("arrow"), new Loc(bench.world, bench.player.location().x(), bench.player.location().y() + 6D,
        bench.player.location().z())));
    arrow.setVelocity(new art.arcane.adapt.platform.value.Vec3(0D, -1D, 0D));
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent(bench.player, arrow,
        arrow, art.arcane.adapt.platform.event.entity.DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false,
        art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
  }
}
