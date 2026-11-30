package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Agility, third ability: Demolition Slide breaks your blocks in the slide path. */
class DemolitionSlideTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void slidingIntoYourBlockBreaksItBackIntoTheInventory() {
    rig.learn(AbilitySlot.THIRD, 1, DemolitionSlide.class);
    rig.bench.upgrade("agility", Slipstream.class, 3);
    BlockRef wall = rig.place(1, SignatureBench.Y, 0, "stone");

    slide();

    assertThat(wall.isAir()).isTrue();
    assertThat(rig.bench.count(Id.minecraft("stone"))).isEqualTo(1);
  }

  @Test
  void walkingIntoItBreaksNothing() {
    rig.learn(AbilitySlot.THIRD, 1, DemolitionSlide.class);
    rig.bench.upgrade("agility", Slipstream.class, 3);
    BlockRef wall = rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.player.setMovement(new Vec3(0.1D, 0D, 0D));

    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));

    assertThat(wall.isAir()).isFalse();
  }

  private void slide() {
    rig.bench.player.setSneaking(true);
    rig.bench.player.setMovement(new Vec3(0.5D, 0D, 0D));
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
  }
}
