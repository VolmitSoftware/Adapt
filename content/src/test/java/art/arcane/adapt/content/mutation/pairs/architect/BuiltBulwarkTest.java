package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.api.mutation.AbilitySlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Discovery, first ability: Built Bulwark armors you by your nearby blocks. */
class BuiltBulwarkTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void yourBlocksNearbyGiveArmorByTheirHardness() {
    BuiltBulwark bulwark = rig.learn(AbilitySlot.FIRST, 1, BuiltBulwark.class);
    rig.bench.platform.items().hardness("obsidian", 50F, 1200F);
    rig.place(2, SignatureBench.Y, 2, "obsidian");

    assertThat(bulwark.armor(rig.bench.player, 1)).isPositive();
    assertThat(bulwark.armor(rig.bench.player, 3)).isGreaterThan(bulwark.armor(rig.bench.player, 1));
  }

  @Test
  void otherBlocksGiveNothing() {
    BuiltBulwark bulwark = rig.learn(AbilitySlot.FIRST, 3, BuiltBulwark.class);
    rig.bench.platform.items().hardness("obsidian", 50F, 1200F);
    rig.block(2, SignatureBench.Y, 2, "obsidian");

    assertThat(bulwark.armor(rig.bench.player, 3)).isZero();
  }
}
