package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Storm Strike bolts told apart from other lightning by the hit just before them. */
class StormWatchTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHerbalism.class, "herbalism");
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void lightningOnAWetPlayersFreshTargetIsTheirStrikeOnce() {
    StormWatch watch = new StormWatch();
    FakeLiving zombie = sea.zombie(2D);
    FakeLiving far = sea.zombie(20D);
    sea.inWater(false);

    watch.hit(melee(zombie));

    assertThat(watch.struck(bolt(far))).isNull();
    StormWatch.Hit hit = watch.struck(bolt(zombie));
    assertThat(hit).isNotNull();
    assertThat(hit.attacker()).isSameAs(sea.bench.player);
    assertThat(hit.target()).isSameAs(zombie);
    assertThat(watch.struck(bolt(zombie))).isNull();
  }

  @Test
  void aDryPlayersHitIsNotWatched() {
    StormWatch watch = new StormWatch();
    FakeLiving zombie = sea.zombie(2D);

    watch.hit(melee(zombie));

    assertThat(watch.struck(bolt(zombie))).isNull();
  }

  private EntityDamageByEntityEvent melee(FakeLiving target) {
    return new EntityDamageByEntityEvent(target, sea.bench.player, sea.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY);
  }

  private LightningStrikeEvent bolt(FakeLiving target) {
    FakeProjectile bolt = new FakeProjectile(Id.minecraft("lightning_bolt"), target.location());
    return new LightningStrikeEvent(sea.bench.world, bolt, target.location(), LightningStrikeEvent.Cause.CUSTOM);
  }
}
