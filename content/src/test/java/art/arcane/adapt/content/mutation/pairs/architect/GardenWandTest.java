package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Herbalism, first ability: Garden Wand plants a field with the wand. */
class GardenWandTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void seedsAimedAtFarmlandPlantTheFlatFace() {
    rig.learn(AbilitySlot.FIRST, 1, GardenWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      for (int z = 2; z <= 4; z++) {
        rig.block(x, SignatureBench.Y - 1, z, "farmland");
      }
    }
    FakeItem seeds = FakeItem.of("wheat_seeds");
    seeds.setAmount(16);
    rig.bench.player.holding(seeds);

    plant();

    assertThat(rig.bench.world.blockAt(1, SignatureBench.Y, 4).type()).isEqualTo(Id.minecraft("wheat"));
    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(7);
  }

  @Test
  void seedsDoNotPlantOnGrass() {
    assertThat(GardenWand.crop(Id.minecraft("wheat_seeds"), Id.minecraft("grass_block"))).isNull();
    assertThat(GardenWand.crop(Id.minecraft("oak_sapling"), Id.minecraft("grass_block"))).isEqualTo(Id.minecraft("oak_sapling"));
  }

  private void plant() {
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), rig.bench.world.blockAt(0, SignatureBench.Y - 1, 3), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
