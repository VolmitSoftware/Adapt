package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Agility, third ability: Ghost Slide shakes off mobs during an invisible slide. */
class GhostSlideTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private Slipstream slipstream;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "agility", SkillAgility.class);
    hunter.mutateOnly();
    slipstream = hunter.bench.upgrade("agility", Slipstream.class, 3);
    hunter.bench.player.setOnGround(true);
    hunter.bench.player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void anInvisibleSlideShakesOffAMobBesideYou() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    hunter.bench.player.setInvisible(true);
    HunterMob zombie = hunter.zombie(1.5D, 0.5D);
    zombie.setTarget(hunter.bench.player);

    slide();

    assertThat(slipstream.sliding(hunter.bench.player)).isTrue();
    assertThat(zombie.target()).isNull();
  }

  @Test
  void theTopLevelSlideShakesOffToo() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    hunter.bench.player.setInvisible(true);
    HunterMob zombie = hunter.zombie(1.5D, 0.5D);
    zombie.setTarget(hunter.bench.player);

    slide();

    assertThat(zombie.target()).isNull();
  }

  @Test
  void aVisibleSlideShakesOffNobody() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    HunterMob zombie = hunter.zombie(1.5D, 0.5D);
    zombie.setTarget(hunter.bench.player);

    slide();

    assertThat(zombie.target()).isEqualTo(hunter.bench.player);
  }

  private void slide() {
    hunter.bench.player.setSneaking(true);
    hunter.bench.adapt.post(new PlayerToggleSneakEvent(hunter.bench.player, true));
    hunter.bench.advance(4);
  }
}
