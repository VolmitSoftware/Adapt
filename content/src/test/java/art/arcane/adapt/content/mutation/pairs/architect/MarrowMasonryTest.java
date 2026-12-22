package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Tragoul, second ability: Marrow Masonry lays bone blocks for health. */
class MarrowMasonryTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "tragoul", SkillTragOul.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void bloodSupportsTheBridgeWithoutTouchingTheHeartFloor() {
    rig.learn(AbilitySlot.SECOND, 1, MarrowMasonry.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    CrimsonTide tide = rig.bench.upgrade("tragoul", CrimsonTide.class, 3);
    tide.fillUndrained(rig.bench.player, 2D);
    rig.bench.player.setSneaking(true);
    rig.bench.player.setOnGround(false);
    rig.bench.player.setHealth(6D);
    for (int step = 0; step < 4; step++) {
      rig.bench.player.moveTo(new Loc(rig.bench.world, 0.5D + (step * 2), SignatureBench.Y, 0.5D));
      rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
    }
    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).type()).isEqualTo(Id.minecraft("bone_block"));
    assertThat(rig.bench.player.health()).isEqualTo(6D);
    assertThat(tide.blood(rig.bench.player)).isOne();
  }

  @Test
  void overADropItLaysABoneBlockAndChargesHealth() {
    rig.learn(AbilitySlot.SECOND, 1, MarrowMasonry.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    rig.bench.player.setSneaking(true);
    rig.bench.player.setOnGround(false);
    rig.bench.player.setHealth(20D);

    for (int step = 0; step < 4; step++) {
      rig.bench.player.moveTo(new Loc(rig.bench.world, 0.5D + (step * 2), SignatureBench.Y, 0.5D));
      rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
    }

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).type()).isEqualTo(Id.minecraft("bone_block"));
    assertThat(rig.bench.player.health()).isEqualTo(19D);
  }

  @Test
  void itStopsAtTheHeartFloor() {
    rig.learn(AbilitySlot.SECOND, 1, MarrowMasonry.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    rig.bench.player.setSneaking(true);
    rig.bench.player.setOnGround(false);
    rig.bench.player.setHealth(6.5D);

    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).isAir()).isTrue();
  }

  @Test
  void itLaysNoMoreThanItsBlocksPerWindow() {
    rig.learn(AbilitySlot.SECOND, 1, MarrowMasonry.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    rig.bench.player.setSneaking(true);
    rig.bench.player.setOnGround(false);
    rig.bench.player.setHealth(20D);

    for (int step = 0; step < 40; step++) {
      rig.bench.player.moveTo(new Loc(rig.bench.world, 0.5D + (step * 2), SignatureBench.Y, 0.5D));
      rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
    }

    int laid = 0;
    for (int step = 0; step < 40; step++) {
      if (rig.bench.world.blockAt(step * 2, SignatureBench.Y - 1, 0).type().equals(Id.minecraft("bone_block"))) {
        laid++;
      }
    }
    assertThat(laid).isEqualTo(32);
  }
}
