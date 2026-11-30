package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.api.mutation.AbilitySlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Hunter, second ability: Snare Fence lays a line of snares. */
class SnareFenceTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void withoutTheWandReadyTheSnareIsSetAlone() {
    rig.learn(AbilitySlot.SECOND, 3, SnareFence.class);
    ItemRef snares = HunterSnareLine.ITEM.create(4);
    rig.bench.player.holding(snares);

    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        snares, rig.block(0, SignatureBench.Y - 1, 2, "stone"), BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(rig.bench.player.inventory().mainHand().amount()).isGreaterThanOrEqualTo(3);
  }
}
