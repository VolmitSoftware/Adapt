package art.arcane.adapt.client.art;

import art.arcane.adapt.mod.AdaptModIdentity;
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

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/** {@link ArtFolder} as a required client resource pack above every other; the loaders add {@link #SOURCE}. */
public final class MinecraftArtPack implements PackResources {
    private static final PackLocationInfo LOCATION = new PackLocationInfo(AdaptModIdentity.ID + "/art",
            Component.literal(AdaptModIdentity.NAME + " Art"), PackSource.BUILT_IN, Optional.empty());
    private static final MinecraftArtPack RESOURCES = new MinecraftArtPack();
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
    public static final RepositorySource SOURCE = (Consumer<Pack> packs) -> {
        ArtFolder.rescan();
        if (!ArtFolder.isEmpty()) {
            packs.accept(new Pack(LOCATION, SUPPLIER,
                    new Pack.Metadata(Component.empty(), PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of()),
                    new PackSelectionConfig(true, Pack.Position.TOP, true)));
        }
    };

    private MinecraftArtPack() {
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
        Path file = type == PackType.CLIENT_RESOURCES && ArtFolder.NAMESPACE.equals(location.getNamespace()) ? ArtFolder.file(location.getPath()) : null;
        return file == null ? null : () -> Files.newInputStream(file);
    }

    @Override
    public void listResources(PackType type, String namespace, String directory, PackResources.ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES || !ArtFolder.NAMESPACE.equals(namespace)) {
            return;
        }
        for (Map.Entry<String, Path> file : ArtFolder.list(directory).entrySet()) {
            Path path = file.getValue();
            output.accept(ResourceLocation.fromNamespaceAndPath(namespace, file.getKey()), () -> Files.newInputStream(path));
        }
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES && !ArtFolder.isEmpty() ? Set.of(ArtFolder.NAMESPACE) : Set.of();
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
