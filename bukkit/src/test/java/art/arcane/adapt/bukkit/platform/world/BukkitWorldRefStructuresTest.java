package art.arcane.adapt.bukkit.platform.world;

import art.arcane.adapt.TestVersion;
import art.arcane.adapt.bukkit.platform.BukkitRegistries;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.ChunkStructures;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.generator.structure.Structure;
import org.bukkit.generator.structure.StructureType;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class BukkitWorldRefStructuresTest {
  @BeforeAll
  static void initializeStructureConstants() {
    TestVersion.initializeRegistries();
    doReturn(null).when(Registry.STRUCTURE_TYPE).getOrThrow(any(Key.class));
    doReturn(null).when(Registry.STRUCTURE).getOrThrow(any(Key.class));
    RegistryAccess access = mock(RegistryAccess.class);
    when(access.getRegistry(RegistryKey.STRUCTURE)).thenReturn(Registry.STRUCTURE);
    try (MockedStatic<RegistryAccess> registryAccess = mockStatic(RegistryAccess.class)) {
      registryAccess.when(RegistryAccess::registryAccess).thenReturn(access);
      assertThat(StructureType.JIGSAW).isNull();
      assertThat(Structure.VILLAGE_PLAINS).isNull();
    }
  }

  @Test
  void spigotReadsStructureStartsThroughTheBukkitChunkApi() {
    Chunk chunk = mock(Chunk.class);
    when(chunk.getX()).thenReturn(2);
    when(chunk.getZ()).thenReturn(-3);
    GeneratedStructure centred = structure("desert_pyramid", new BoundingBox(36D, 60D, -44D, 56D, 80D, -36D));
    GeneratedStructure elsewhere = structure("jigsaw", new BoundingBox(0D, 60D, -60D, 40D, 90D, -20D));
    when(chunk.getStructures()).thenReturn(List.of(centred, elsewhere));

    ChunkStructures read;
    try (MockedStatic<BukkitRegistries> registries = mockStatic(BukkitRegistries.class)) {
      registries.when(() -> BukkitRegistries.keyOrThrow(Structure.class, centred.getStructure()))
          .thenReturn(NamespacedKey.minecraft("desert_pyramid"));
      registries.when(() -> BukkitRegistries.keyOrThrow(Structure.class, elsewhere.getStructure()))
          .thenReturn(NamespacedKey.minecraft("village_plains"));
      read = BukkitWorldRef.structureReader(false).apply(chunk);
    }

    assertThat(read.references()).isEmpty();
    assertThat(read.starts()).containsExactly(new art.arcane.adapt.platform.world.GeneratedStructure(
        Id.minecraft("desert_pyramid"), Id.minecraft("desert_pyramid"), new Box(36D, 60D, -44D, 56D, 80D, -36D)));
  }

  private static GeneratedStructure structure(String typeKey, BoundingBox bounds) {
    StructureType type = mock(StructureType.class);
    when(type.getKey()).thenReturn(NamespacedKey.minecraft(typeKey));
    Structure structure = mock(Structure.class);
    when(structure.getStructureType()).thenReturn(type);
    GeneratedStructure generated = mock(GeneratedStructure.class);
    when(generated.getStructure()).thenReturn(structure);
    when(generated.getBoundingBox()).thenReturn(bounds);
    return generated;
  }
}
