package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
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
  void aSnareSetWithTheWandReadyLaysALineEvenThoughTheSnareCancelsTheClick() {
    rig.learn(AbilitySlot.SECOND, 3, SnareFence.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.upgrade("hunter", StalkersTrail.class, 3);
    rig.bench.player.setSneaking(true);
    for (int z = 0; z <= 18; z++) {
      rig.block(0, SignatureBench.Y - 1, z, "stone");
    }
    rig.bench.player.holding(HunterSnares.buildSnareItem(12));

    BridgedPost.post(rig.bench.adapt.bus(), () -> new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, rig.bench.player.inventory().mainHand(), rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0),
        BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(rig.bench.player.inventory().mainHand().amount()).isLessThan(11);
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
