package art.arcane.adapt.client.items.look;

import art.arcane.adapt.client.assets.ReceivedAssets;
import art.arcane.adapt.engine.asset.PngImages;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.engine.item.look.ItemLookFile;
import art.arcane.adapt.engine.item.look.ItemLookFiles;
import art.arcane.adapt.engine.item.look.VanillaItems;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLooks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The client resource pack that draws the item looks addons on the server ship. The mod's own resources know only the
 * built-in looks, so once the server's files settle this pack holds every look's files, built in and received, plus the
 * received textures; sitting above the mod's resources it replaces the same vanilla material files. Without received
 * looks it holds nothing. A change reloads the client's resources once. The client thread writes, resource reloads read.
 */
public final class ItemLookPack {
    private static final String ASSETS = "assets/";
    private static final String LOOKS = "looks/";
    private static final String JSON = ".json";
    private static final int TEXTURE_SIZE = 16;

    private final String version;
    private final Runnable reload;
    private volatile Map<String, byte[]> files = Map.of();
    private int seen = -1;

    /** The pack of a client on Minecraft {@code version}. */
    public ItemLookPack(String version, Runnable reload) {
        this.version = Objects.requireNonNull(version, "version");
        this.reload = Objects.requireNonNull(reload, "reload");
    }

    /** Rebuilds the files when the received ones changed and settled, reloading when the result differs; every client tick. */
    public void tick(ReceivedAssets assets) {
        int revision = assets.revision();
        if (revision == seen || !assets.settled()) {
            return;
        }
        seen = revision;
        Map<String, byte[]> received = new TreeMap<>();
        for (String resource : assets.resources()) {
            received.put(resource, assets.bytes(resource));
        }
        Map<String, byte[]> next = build(version, received);
        if (!same(files, next)) {
            files = next;
            reload.run();
        }
    }

    /** The file below {@code assets/<namespace>/} at {@code path}, or null. */
    public byte[] file(String namespace, String path) {
        return files.get(ASSETS + namespace + '/' + path);
    }

    /** Every file below {@code assets/<namespace>/<folder>/}, by its path below {@code assets/<namespace>/}. */
    public Map<String, byte[]> list(String namespace, String folder) {
        String root = ASSETS + namespace + '/';
        String prefix = root + folder + '/';
        Map<String, byte[]> found = new TreeMap<>();
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (file.getKey().startsWith(prefix)) {
                found.put(file.getKey().substring(root.length()), file.getValue());
            }
        }
        return found;
    }

    /** The namespaces the files are in. */
    public Set<String> namespaces() {
        Set<String> namespaces = new TreeSet<>();
        for (String path : files.keySet()) {
            namespaces.add(path.substring(ASSETS.length(), path.indexOf('/', ASSETS.length())));
        }
        return namespaces;
    }

    /**
     * The pack's files for {@code received} (resource id to bytes): empty unless an addon look there has a 16x16
     * texture {@code <namespace>:textures/item/<path>.png} and a number no look before it has, as the server accepts them,
     * in the asset format and over the vanilla art of Minecraft {@code version}.
     */
    public static Map<String, byte[]> build(String version, Map<String, byte[]> received) {
        Set<Integer> taken = new HashSet<>();
        for (ItemLook look : ItemLooks.drawn()) {
            taken.add(look.number());
        }
        List<ItemLook> looks = new ArrayList<>(ItemLooks.drawn());
        Map<String, byte[]> textures = new TreeMap<>();
        for (Map.Entry<String, byte[]> file : new TreeMap<>(received).entrySet()) {
            Id id = lookId(file.getKey());
            if (id == null) {
                continue;
            }
            ItemLook look;
            try {
                look = ItemLookFile.parse(id, file.getValue());
            } catch (IllegalArgumentException broken) {
                continue;
            }
            byte[] texture = received.get(look.art().namespace() + ":textures/" + look.art().path() + ".png");
            int[] size = PngImages.size(texture);
            if (size != null && size[0] == TEXTURE_SIZE && size[1] == TEXTURE_SIZE && taken.add(look.number())) {
                looks.add(look);
                textures.put(look.texturePath(), texture);
            }
        }
        if (textures.isEmpty()) {
            return Map.of();
        }
        VanillaItems vanilla = VanillaItems.builtin();
        Map<String, byte[]> built = new TreeMap<>(ItemLookFiles.files(vanilla.release(version), looks, vanilla));
        built.putAll(textures);
        return Collections.unmodifiableMap(built);
    }

    private static Id lookId(String resource) {
        int colon = resource.indexOf(':');
        if (colon <= 0 || !resource.startsWith(LOOKS, colon + 1) || !resource.endsWith(JSON)) {
            return null;
        }
        String namespace = resource.substring(0, colon);
        if (Id.ADAPT.equals(namespace)) {
            return null;
        }
        return Id.tryParse(namespace + ':' + resource.substring(colon + 1 + LOOKS.length(), resource.length() - JSON.length()));
    }

    private static boolean same(Map<String, byte[]> left, Map<String, byte[]> right) {
        if (!left.keySet().equals(right.keySet())) {
            return false;
        }
        for (Map.Entry<String, byte[]> file : left.entrySet()) {
            if (!Arrays.equals(file.getValue(), right.get(file.getKey()))) {
                return false;
            }
        }
        return true;
    }
}
