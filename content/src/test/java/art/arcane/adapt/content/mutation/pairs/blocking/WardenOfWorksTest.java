package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Blocking leading Architect, third ability: Warden of Works keeps mob blasts and endermen off placed blocks. */
class WardenOfWorksTest {
  private static final Id PLACED = Id.minecraft("cobblestone");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "architect", SkillArchitect.class);
    shield.shield();
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void placedBlocksNearAShieldCarrierSurviveACreeperAndNaturalOnesBreak() {
    shield.ability(AbilitySlot.THIRD, 1, WardenOfWorks.class);
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      List<BlockRef> cells = List.of(cell(3, "cobblestone"), cell(4, "dirt"));

      EntityExplodeEvent blast = explode("creeper", 5, cells);

      assertThat(blast.blocks()).containsExactly(cells.get(1));
      assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(1);
    }
  }

  @Test
  void ghastFireballsAndWitherSkullsAreHeldBackToo() {
    shield.ability(AbilitySlot.THIRD, 1, WardenOfWorks.class);
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      List<BlockRef> cells = List.of(cell(3, "cobblestone"));

      assertThat(explode("fireball", 5, cells).blocks()).isEmpty();
      assertThat(explode("wither_skull", 5, cells).blocks()).isEmpty();
    }
  }

  @Test
  void aLevelChangeStretchesTheRadius() {
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      shield.ability(AbilitySlot.THIRD, 1, WardenOfWorks.class);
      assertThat(explode("creeper", 30, List.of(cell(3, "cobblestone"))).blocks()).hasSize(1);
    }
    shield.close();
    start();
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      shield.ability(AbilitySlot.THIRD, 3, WardenOfWorks.class);
      assertThat(explode("creeper", 30, List.of(cell(3, "cobblestone"))).blocks()).isEmpty();
    }
  }

  @Test
  void beyondTheRadiusEveryBlockBreaks() {
    shield.ability(AbilitySlot.THIRD, 1, WardenOfWorks.class);
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      assertThat(explode("creeper", 60, List.of(cell(3, "cobblestone"))).blocks()).hasSize(1);
    }
  }

  @Test
  void tntStillBreaksPlacedBlocks() {
    shield.ability(AbilitySlot.THIRD, 3, WardenOfWorks.class);
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      assertThat(explode("tnt", 5, List.of(cell(3, "cobblestone"))).blocks()).hasSize(1);
    }
  }

  @Test
  void withoutAShieldNothingIsHeldBack() {
    shield.ability(AbilitySlot.THIRD, 3, WardenOfWorks.class);
    shield.bench.player.inventory().setOffHand(FakeItem.empty());
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      assertThat(explode("creeper", 5, List.of(cell(3, "cobblestone"))).blocks()).hasSize(1);
    }
  }

  @Test
  void anEndermanCannotLiftAPlacedBlockButTakesANaturalOne() {
    shield.ability(AbilitySlot.THIRD, 1, WardenOfWorks.class);
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      EntityRef enderman = spawn("enderman", 5);

      EntityChangeBlockEvent placed = shield.bench.adapt.post(new EntityChangeBlockEvent(enderman, cell(3, "cobblestone"),
          FakeBlockState.of("air")));
      EntityChangeBlockEvent natural = shield.bench.adapt.post(new EntityChangeBlockEvent(enderman, cell(4, "dirt"),
          FakeBlockState.of("air")));

      assertThat(placed.isCancelled()).isTrue();
      assertThat(natural.isCancelled()).isFalse();
    }
  }

  @Test
  void theShieldWearsOnePerEightSavedBlocksAndNeverBreaks() {
    shield.ability(AbilitySlot.THIRD, 1, WardenOfWorks.class);
    try (MockedStatic<XpProvenance> provenance = provenance(true)) {
      List<BlockRef> many = new ArrayList<>();
      for (int x = 0; x < 17; x++) {
        many.add(shield.bench.world.blockAt(3 + x, Y, 3));
        many.get(x).setType(PLACED, false);
      }
      explode("creeper", 5, many);
      assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(3);

      ItemRef worn = FakeItem.tool("shield", 336).withDamage(335);
      shield.bench.player.inventory().setOffHand(worn);
      explode("creeper", 5, many);

      assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(335);
    }
  }

  @Test
  void withProvenanceOffNothingCountsAsPlacedAndEverythingBreaks() {
    shield.ability(AbilitySlot.THIRD, 3, WardenOfWorks.class);
    try (MockedStatic<XpProvenance> provenance = provenance(false)) {
      assertThat(explode("creeper", 5, List.of(cell(3, "cobblestone"))).blocks()).hasSize(1);
    }
  }

  private MockedStatic<XpProvenance> provenance(boolean on) {
    MockedStatic<XpProvenance> mock = mockStatic(XpProvenance.class, CALLS_REAL_METHODS);
    mock.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
        .thenAnswer((InvocationOnMock call) -> on && PLACED.equals(call.<BlockRef>getArgument(0).type()));
    return mock;
  }

  private BlockRef cell(int x, String type) {
    BlockRef block = shield.bench.world.blockAt(x, Y, 3);
    block.setType(Id.minecraft(type), false);
    return block;
  }

  private EntityRef spawn(String type, double z) {
    return shield.bench.world.spawn(Id.minecraft(type), new Loc(shield.bench.world, 0.5D, Y, z, 0F, 0F),
        (EntityRef prepared) -> {
        });
  }

  private EntityExplodeEvent explode(String type, double z, List<BlockRef> blocks) {
    EntityRef source = spawn(type, z);
    return shield.bench.adapt.post(new EntityExplodeEvent(source, source.location(), blocks, 1F));
  }
}
