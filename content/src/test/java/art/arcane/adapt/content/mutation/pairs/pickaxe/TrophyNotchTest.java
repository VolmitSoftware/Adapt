package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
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

/** Pickaxes leading Swords, third ability: Trophy Notch counts a pickaxe kill of a hostile mob as an heirloom kill. */
class TrophyNotchTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem sword;
  private final Map<ItemRef, Object> heirlooms = new IdentityHashMap<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSwords.class));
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
    bench.kit.mutate("pickaxe", "swords");
    PickaxeKit.pickaxe(bench);
    sword = FakeItem.tool("iron_sword", 250);
    bench.player.inventory().setItem(1, sword);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DeclaredContent.class);
    bench.close();
  }

  @Test
  void aPickaxeKillOfAZombieNotchesTheHeirloomAtTheTopLevel() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.THIRD, 3);
    heirloom();

    PickaxeKit.kill(bench, zombie());

    ItemRef blade = bench.player.inventory().item(1);
    assertThat(blade.data().getOrDefault(SwordsHeirloomEdge.KILLS_KEY, 0)).isEqualTo(1);
    assertThat(SwordsDeclarations.HEIRLOOM.read(blade)).map(SwordsDeclarations.Heirloom::kills).contains(1);
  }

  @Test
  void anOrdinarySwordIsNotNotched() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.THIRD, 3);

    PickaxeKit.kill(bench, zombie());

    assertThat(bench.player.inventory().item(1).data().has(SwordsHeirloomEdge.KILLS_KEY)).isFalse();
  }

  @Test
  void aSwordKillIsNotNotchedTwice() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.THIRD, 3);
    heirloom();
    bench.player.holding(FakeItem.tool("stone_sword", 131));

    PickaxeKit.kill(bench, zombie());

    assertThat(bench.player.inventory().item(1).data().getOrDefault(SwordsHeirloomEdge.KILLS_KEY, 0)).isZero();
  }

  @Test
  void aSpawnerMobKillNotchesNothing() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.THIRD, 3);
    heirloom();
    FakeLiving zombie = zombie();
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    PickaxeKit.kill(bench, zombie);

    assertThat(bench.player.inventory().item(1).data().getOrDefault(SwordsHeirloomEdge.KILLS_KEY, 0)).isZero();
  }

  @Test
  void aCowKillNotchesNothing() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.THIRD, 3);
    heirloom();
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 2D, 61D, 2D)));

    PickaxeKit.kill(bench, cow);

    assertThat(bench.player.inventory().item(1).data().getOrDefault(SwordsHeirloomEdge.KILLS_KEY, 0)).isZero();
  }

  private void heirloom() {
    sword.data().set(SwordsHeirloomEdge.FLAG_KEY, (byte) 1);
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 2D, 61D, 2D);
  }
}
