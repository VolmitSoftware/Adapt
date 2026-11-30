package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Enchanting, second ability: Lapis Footing burns lapis for foundation glass. */
class LapisFootingTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void overADropItBurnsLapisForGlass() {
    rig.learn(AbilitySlot.SECOND, 1, LapisFooting.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    rig.bench.player.inventory().setItem(3, FakeItem.of("lapis_lazuli"));
    rig.bench.player.setSneaking(true);
    rig.bench.player.setOnGround(false);

    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).type()).isEqualTo(Id.minecraft("tinted_glass"));
    assertThat(rig.bench.count(Id.minecraft("lapis_lazuli"))).isZero();
  }

  @Test
  void withoutLapisNothingIsLaid() {
    rig.learn(AbilitySlot.SECOND, 3, LapisFooting.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    rig.bench.player.setSneaking(true);
    rig.bench.player.setOnGround(false);

    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).isAir()).isTrue();
  }
}
