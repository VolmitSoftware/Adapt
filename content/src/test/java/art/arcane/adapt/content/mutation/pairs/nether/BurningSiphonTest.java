package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BurningSiphonTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillTragOul.class, "tragoul");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void whileBurningYourHitsHealYou() {
    nether.learn(AbilitySlot.SECOND, 1, BurningSiphon.class);
    nether.bench.player.setFireTicks(100);
    nether.bench.player.setHealth(5D);

    nether.bench.kit.hit(nether.bench.player, nether.zombie(1.5D, 1.5D), 10D, false);

    assertThat(nether.bench.player.health()).isGreaterThan(5D);
  }

  @Test
  void aColdHitHealsNothing() {
    nether.learn(AbilitySlot.SECOND, 3, BurningSiphon.class);
    nether.bench.player.setHealth(5D);

    nether.bench.kit.hit(nether.bench.player, nether.zombie(1.5D, 1.5D), 10D, false);

    assertThat(nether.bench.player.health()).isEqualTo(5D);
  }

  @Test
  void withSoulSiphonTurnedOffNothingHeals() {
    nether.learn(AbilitySlot.SECOND, 3, BurningSiphon.class);
    NetherBench.disable(TragoulSoulSiphon.ID);
    nether.bench.player.setFireTicks(100);
    nether.bench.player.setHealth(5D);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    nether.bench.kit.hit(nether.bench.player, zombie, 10D, false);

    assertThat(nether.bench.player.health()).isEqualTo(5D);
  }

  @Test
  void hittingAnArmorStandHealsNothing() {
    nether.learn(AbilitySlot.SECOND, 3, BurningSiphon.class);
    nether.bench.player.setFireTicks(100);
    nether.bench.player.setHealth(5D);
    FakeLiving stand = nether.mob("armor_stand", 1.5D, 1.5D);
    stand.trait(EntityTrait.ARMOR_STAND);
    stand.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    stand.setHealth(20D);

    nether.bench.kit.hit(nether.bench.player, stand, 10D, false);

    assertThat(nether.bench.player.health()).isEqualTo(5D);
  }
}
