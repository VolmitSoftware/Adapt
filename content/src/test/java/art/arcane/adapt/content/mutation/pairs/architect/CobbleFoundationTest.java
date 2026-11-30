package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Pickaxe, second ability: Cobble Foundation lays real stone from your inventory. */
class CobbleFoundationTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "pickaxe", SkillPickaxes.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void sneakingOverADropLaysCobblestoneFromTheInventory() {
    rig.learn(AbilitySlot.SECOND, 1, CobbleFoundation.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    FakeItem cobble = FakeItem.of("cobblestone");
    cobble.setAmount(10);
    rig.bench.player.inventory().setItem(2, cobble);
    rig.bench.player.setSneaking(true);

    move();

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).type()).isEqualTo(Id.minecraft("cobblestone"));
    assertThat(rig.bench.count(Id.minecraft("cobblestone"))).isEqualTo(9);
  }

  @Test
  void withoutStoneNothingIsLaid() {
    rig.learn(AbilitySlot.SECOND, 1, CobbleFoundation.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    rig.bench.player.setSneaking(true);

    move();

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).isAir()).isTrue();
  }

  private void move() {
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
  }
}
