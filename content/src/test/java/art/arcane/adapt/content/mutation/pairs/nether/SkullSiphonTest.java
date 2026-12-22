package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import static org.assertj.core.api.Assertions.within;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkullSiphonTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillTragOul.class, "tragoul");
    NetherBench.disable(Id.adapt("tragoul/soul_siphon"));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSkullHitHealsYouForPartOfItsDamage() {
    nether.learn(AbilitySlot.FIRST, 1, SkullSiphon.class);
    nether.bench.player.setHealth(10D);

    strike(10D);

    assertThat(nether.bench.player.health()).isCloseTo(13D, within(1.0E-9D));
  }

  @Test
  void theTopLevelDrinksSixtyPercent() {
    nether.learn(AbilitySlot.FIRST, 3, SkullSiphon.class);
    nether.bench.player.setHealth(10D);

    strike(10D);

    assertThat(nether.bench.player.health()).isCloseTo(16D, within(1.0E-9D));
  }

  @Test
  void otherHitsDrinkNothing() {
    nether.learn(AbilitySlot.FIRST, 3, SkullSiphon.class);
    nether.bench.player.setHealth(10D);
    FakeLiving zombie = nether.zombie(2D, 0.5D);

    nether.bench.kit.hit(nether.bench.player, zombie, 10D, false);

    assertThat(nether.bench.player.health()).isEqualTo(10D);
  }

  private void strike(double damage) {
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    FakeProjectile skull = nether.skull(zombie.location(), Vec3.ZERO);
    nether.bench.adapt.post(new EntityDamageByEntityEvent(zombie, skull, nether.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("wither_skull"), damage, false, FinalDamage.IDENTITY));
  }
}
