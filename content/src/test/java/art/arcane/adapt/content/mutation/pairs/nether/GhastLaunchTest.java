package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class GhastLaunchTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aCrouchJumpWithAMaceStartsTheFlightFromRest() {
    nether.learn(AbilitySlot.SECOND, 3, GhastLaunch.class);
    nether.bench.player.holding(FakeItem.tool("mace", 500));
    nether.bench.player.setSneaking(true);
    nether.bench.adapt.post(new PlayerJumpEvent(nether.bench.player, nether.bench.player.location()));
    nether.bench.advance(1);
    assertThat(nether.bench.player.velocity().z()).isPositive();
    nether.bench.player.setFallDistance(9F);
    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void aBlastLaunchesYouAlongYourLookAndTheLandingIsSoft() {
    nether.learn(AbilitySlot.SECOND, 1, GhastLaunch.class);
    nether.blast(nether.fireball(new Loc(nether.bench.world, 1D, 62D, 1D)), nether.bench.player, 2D);
    nether.bench.advance(1);

    assertThat(nether.bench.player.velocity().z()).isPositive();
    nether.bench.player.setFallDistance(8F);
    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void aLongerFallThanTheLevelAllowsStillHurts() {
    nether.learn(AbilitySlot.SECOND, 1, GhastLaunch.class);
    nether.blast(nether.fireball(new Loc(nether.bench.world, 1D, 62D, 1D)), nether.bench.player, 2D);
    nether.bench.player.setFallDistance(14F);

    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void aFallWithoutABlastHurts() {
    nether.learn(AbilitySlot.SECOND, 3, GhastLaunch.class);
    nether.bench.player.setFallDistance(5F);

    assertThat(fall().isCancelled()).isFalse();
  }

  private EntityDamageEvent fall() {
    return nether.bench.adapt.post(new EntityDamageEvent(nether.bench.player, DamageCause.FALL, Id.minecraft("fall"), 4D,
        FinalDamage.IDENTITY));
  }
}
