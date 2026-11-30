package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Swords, second ability: High Ground strengthens sword hits from your pillar. */
class HighGroundTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "swords", SkillSwords.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aSwordHitFromYourPillarOnAMobBelowHitsHarder() {
    rig.learn(AbilitySlot.SECOND, 1, HighGround.class);
    rig.bench.player.setSneaking(true);
    rig.place(0, SignatureBench.Y - 1, 0, "dirt");
    rig.bench.player.holding(FakeItem.tool("iron_sword", 250).withToolActions(ToolKind.SWORD));
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y - 3, 2.5D);

    EntityDamageByEntityEvent hit = rig.bench.kit.hit(rig.bench.player, zombie, 10D, false);

    assertThat(hit.damage()).isEqualTo(13D);
  }

  @Test
  void aHitOnALevelMobIsUnchanged() {
    rig.learn(AbilitySlot.SECOND, 3, HighGround.class);
    rig.bench.player.setSneaking(true);
    rig.place(0, SignatureBench.Y - 1, 0, "dirt");
    rig.bench.player.holding(FakeItem.tool("iron_sword", 250).withToolActions(ToolKind.SWORD));
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 2.5D);

    EntityDamageByEntityEvent hit = rig.bench.kit.hit(rig.bench.player, zombie, 10D, false);

    assertThat(hit.damage()).isEqualTo(10D);
  }
}
