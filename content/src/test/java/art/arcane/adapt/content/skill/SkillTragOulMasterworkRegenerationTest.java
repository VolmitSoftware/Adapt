package art.arcane.adapt.content.skill;

import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The TragOul masterwork's Regeneration answers a low-health hit even when that hit pays no TragOul XP. */
class SkillTragOulMasterworkRegenerationTest {
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;

  private TestAdapt adapt;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void aLowHealthHitRightAfterAnotherHitStillRegenerates() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Trag", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    AdaptPlayer profile = adapt.join(player);
    profile.getData().addMasterwork(SkillTragOul.ID);
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    platform.world().add(zombie);
    platform.host().track(zombie);

    hit(player, zombie);
    player.setHealth(6D);
    hit(player, zombie);

    assertThat(player.hasEffect(REGENERATION)).isTrue();
  }

  @Test
  void aHighHealthHitGivesNoRegeneration() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Trag", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    adapt.join(player).getData().addMasterwork(SkillTragOul.ID);
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    platform.world().add(zombie);
    platform.host().track(zombie);

    hit(player, zombie);

    assertThat(player.hasEffect(REGENERATION)).isFalse();
  }

  private void hit(FakePlayer player, FakeLiving attacker) {
    adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 0.2D, false, FinalDamage.IDENTITY));
  }
}
