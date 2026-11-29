package art.arcane.adapt.client.items.look;

import art.arcane.adapt.engine.item.look.ItemLookFiles;
import art.arcane.adapt.mod.AdaptModIdentity;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/** {@link ItemLookPack} as a required client resource pack above every other; the loaders add {@link #SOURCE}. */
public final class MinecraftItemLookPack implements PackResources {
    public static final ItemLookPack PACK = new ItemLookPack(ItemLookFiles.Family.LEGACY, () -> Minecraft.getInstance().reloadResourcePacks());
    private static final PackLocationInfo LOCATION = new PackLocationInfo(AdaptModIdentity.ID + "/item_looks",
            Component.literal(AdaptModIdentity.NAME), PackSource.BUILT_IN, Optional.empty());
    private static final MinecraftItemLookPack RESOURCES = new MinecraftItemLookPack();
    private static final Pack.ResourcesSupplier SUPPLIER = new Pack.ResourcesSupplier() {
        @Override
        public PackResources openPrimary(PackLocationInfo location) {
            return RESOURCES;
        }

        @Override
        public PackResources openFull(PackLocationInfo location, Pack.Metadata metadata) {
            return RESOURCES;
        }
    };
    public static final RepositorySource SOURCE = (Consumer<Pack> packs) -> packs.accept(new Pack(LOCATION, SUPPLIER,
            new Pack.Metadata(Component.empty(), PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of()),
            new PackSelectionConfig(true, Pack.Position.TOP, true)));

    private MinecraftItemLookPack() {
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
        byte[] bytes = type == PackType.CLIENT_RESOURCES ? PACK.file(location.getNamespace(), location.getPath()) : null;
        return bytes == null ? null : () -> new ByteArrayInputStream(bytes);
    }

    @Override
    public void listResources(PackType type, String namespace, String directory, PackResources.ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES) {
            return;
        }
        for (Map.Entry<String, byte[]> file : PACK.list(namespace, directory).entrySet()) {
            byte[] bytes = file.getValue();
            output.accept(ResourceLocation.fromNamespaceAndPath(namespace, file.getKey()), () -> new ByteArrayInputStream(bytes));
        }
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? PACK.namespaces() : Set.of();
    }

    @Override
    public PackLocationInfo location() {
        return LOCATION;
    }

    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return null;
    }

    @Override
    public <T> T getMetadataSection(MetadataSectionSerializer<T> serializer) {
        return null;
    }

    @Override
    public void close() {
    }
}
