package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Ranged, third ability: Orb Charged Draw pulls bow kill experience in and charges the next shot. */
class OrbChargedDrawTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aBowKillComesToYouAndChargesTheNextShotAtTheFirstLevel() {
    bench.ability("enchanting", "ranged", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "ranged", AbilitySlot.THIRD, OrbChargedDraw.class)).isNotNull();

    EntityDeathEvent death = kill(arrow(), 9);

    assertThat(death.droppedExp()).isZero();
    assertThat(bench.player.totalExperience()).isEqualTo(9);
    assertThat(nextShot()).isCloseTo(7D, within(1.0E-9D));
    assertThat(nextShot()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theTopLevelStoresUpToEightOrbs() {
    bench.ability("enchanting", "ranged", AbilitySlot.THIRD, 3);

    kill(arrow(), 30);

    assertThat(nextShot()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void aMeleeKillStoresNothing() {
    bench.ability("enchanting", "ranged", AbilitySlot.THIRD, 3);

    EntityDeathEvent death = kill(bench.player, 9);

    assertThat(death.droppedExp()).isEqualTo(9);
    assertThat(nextShot()).isCloseTo(4D, within(1.0E-9D));
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 4D, 62D, 0D, 0F, 0F)));
    arrow.setShooter(bench.player);
    return arrow;
  }

  private EntityDeathEvent kill(EntityRef direct, int experience) {
    TestMob victim = TestMob.spawn(bench.platform, "zombie", 5D, 0D);
    return bench.adapt.post(new EntityDeathEvent(victim, bench.player, direct, bench.player, DamageCause.PROJECTILE,
        new ArrayList<>(), experience));
  }

  private double nextShot() {
    FakeProjectile arrow = arrow();
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.tool("bow", 384), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, 1F, true));
    TestMob target = TestMob.spawn(bench.platform, "zombie", 6D, 0D);
    return bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY)).damage();
  }
}
