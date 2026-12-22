package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** A blade whose banked kills changed outside Heirloom Edge shows the new count once refreshed. */
class SwordsHeirloomEdgeRefreshTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final Map<ItemRef, Object> heirlooms = new IdentityHashMap<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class));
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }

      @Override
      @SuppressWarnings("unchecked")
      public <D> Optional<D> readComponent(ItemComponent.Definition<D> definition, ItemRef item) {
        return definition == SwordsDeclarations.HEIRLOOM && heirlooms.containsKey(item)
            ? Optional.of((D) heirlooms.get(item)) : Optional.empty();
      }

      @Override
      public <D> boolean writeComponent(ItemComponent.Definition<D> definition, ItemRef item, D value) {
        if (definition != SwordsDeclarations.HEIRLOOM) {
          return false;
        }
        heirlooms.put(item, value);
        return true;
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DeclaredContent.class);
    bench.close();
  }

  @Test
  void refreshingWritesTheBankedKillsAndBonus() {
    FakeItem sword = heirloomBlade(5, 1.5D);

    SwordsHeirloomEdge.refreshLore(sword);

    Optional<SwordsDeclarations.Heirloom> heirloom = SwordsDeclarations.HEIRLOOM.read(sword);
    assertThat(heirloom).isPresent();
    assertThat(heirloom.get().kills()).isEqualTo(5);
    assertThat(heirloom.get().bonus()).isEqualTo(1.5D);
  }

  @Test
  void refreshingKeepsTheSpeciesAlreadyWritten() {
    FakeItem sword = heirloomBlade(2, 0D);
    SwordsDeclarations.HEIRLOOM.write(sword, new SwordsDeclarations.Heirloom(1, 0D, List.of("minecraft:zombie")));

    SwordsHeirloomEdge.refreshLore(sword);

    assertThat(SwordsDeclarations.HEIRLOOM.read(sword)).get()
        .isEqualTo(new SwordsDeclarations.Heirloom(2, 0D, List.of("minecraft:zombie")));
  }

  private static FakeItem heirloomBlade(int kills, double bonus) {
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    sword.data().set(SwordsHeirloomEdge.FLAG_KEY, (byte) 1);
    sword.data().set(SwordsHeirloomEdge.KILLS_KEY, kills);
    sword.data().set(SwordsHeirloomEdge.BONUS_KEY, bonus);
    return sword;
  }
}
