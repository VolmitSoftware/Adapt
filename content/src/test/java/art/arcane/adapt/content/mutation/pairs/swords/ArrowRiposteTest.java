package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Ranged, second ability: Arrow Riposte spends a shield block on the next arrow. */
class ArrowRiposteTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillRanged.class, "ranged", AbilitySlot.SECOND);
    swords.bench.player.inventory().setOffHand(FakeItem.of("shield"));
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aBlockedShotArmsTheNextArrow() {
    swords.ability(1);
    assertThat(swords.handler(ArrowRiposte.class)).isNotNull();
    swords.riposteWindow();
    swords.bench.player.setBlocking(true);
    struck(swords.bench.player, arrow(swords.zombie));
    swords.bench.player.setBlocking(false);

    assertThat(struck(swords.zombie, arrow(swords.bench.player)).damage()).isGreaterThan(10D);
    assertThat(struck(swords.zombie, arrow(swords.bench.player)).damage()).isEqualTo(10D);
  }

  @Test
  void anUnblockedShotArmsNothing() {
    swords.ability(3);
    swords.riposteWindow();
    struck(swords.bench.player, arrow(swords.zombie));

    assertThat(struck(swords.zombie, arrow(swords.bench.player)).damage()).isEqualTo(10D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItShootsPlain() {
    swords.ability(0);
    swords.bench.player.setBlocking(true);
    struck(swords.bench.player, arrow(swords.zombie));
    swords.bench.player.setBlocking(false);

    assertThat(struck(swords.zombie, arrow(swords.bench.player)).damage()).isEqualTo(10D);
  }

  private FakeProjectile arrow(EntityRef shooter) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(swords.bench.world, 0.5D, 62D, 1.5D));
    arrow.setShooter(shooter);
    return swords.bench.world.add(arrow);
  }

  private EntityDamageByEntityEvent struck(EntityRef victim, FakeProjectile arrow) {
    return swords.bench.adapt.post(new EntityDamageByEntityEvent(victim, arrow, arrow.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY));
  }
}
