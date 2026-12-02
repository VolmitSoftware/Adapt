package art.arcane.adapt.client.art;

import art.arcane.adapt.mod.AdaptModIdentity;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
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
import java.util.stream.Stream;

/** {@link ArtFolder} as a required client resource pack above every other; the loaders add {@link #SOURCE}. */
public final class MinecraftArtPack implements PackResources {
    private static final PackLocationInfo LOCATION = new PackLocationInfo(AdaptModIdentity.ID + "/art",
            Component.literal(AdaptModIdentity.NAME + " Art"), PackSource.BUILT_IN, Optional.empty());
    private static final MinecraftArtPack RESOURCES = new MinecraftArtPack();
    private static final Pack.ResourcesSupplier SUPPLIER = new Pack.ResourcesSupplier() {
        @Override
        public PackMetadataResources openMetadata(PackLocationInfo location) {
            return RESOURCES;
        }

        @Override
        public Stream<PackResources> openResources(PackLocationInfo location, Pack.Metadata metadata) {
            return Stream.of(RESOURCES);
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
    public IoSupplier<InputStream> getResource(PackType type, Identifier location) {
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
            output.accept(Identifier.fromNamespaceAndPath(namespace, file.getKey()), () -> Files.newInputStream(path));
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
    public <T> T getMetadataSection(MetadataSectionType<T> type) {
        return null;
    }

    @Override
    public void close() {
    }
}
