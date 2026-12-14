package art.arcane.adapt.pack.neighbor;

import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.pack.link.PackArtifact;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

class BridgePackTest {
  private static final JsonObject THEIRS = JsonParser.parseString(NeighborFixtures.THEIR_PAPER).getAsJsonObject();

  @Test
  void adaptsNumbersKeepAdaptsArtAndEveryOtherStackGoesToTheNeighbour() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());
    ItemLook look = NeighborFixtures.looks("paper").getFirst();

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor("ItemsAdder", Map.of("paper", THEIRS))));

    assertThat(built.shared()).containsExactly(new BridgePack.Shared("paper", "ItemsAdder", false));
    Map<String, String> files = files(built.artifact());
    assertThat(files).containsOnlyKeys("assets/minecraft/items/paper.json", "pack.mcmeta");
    assertThat(JsonParser.parseString(files.get("pack.mcmeta")).getAsJsonObject().has("overlays")).isFalse();
    JsonObject dispatch = JsonParser.parseString(files.get("assets/minecraft/items/paper.json")).getAsJsonObject()
        .getAsJsonObject("model");
    assertThat(dispatch.get("fallback")).isEqualTo(THEIRS.get("model"));
    JsonArray entries = dispatch.getAsJsonArray("entries");
    assertThat(model(entries, look.number()).getAsJsonObject().get("model").getAsString()).isEqualTo(look.art().toString());
    assertThat(model(entries, look.number() + 1)).isEqualTo(THEIRS.get("model"));
  }

  @Test
  void adaptsItemOverlaysAreJoinedForTheClientsTheyApplyTo() throws IOException {
    ItemLook look = NeighborFixtures.looks("paper").getFirst();
    JsonObject base = BridgePack.own(NeighborFixtures.adaptPack()).items().get("paper");
    JsonObject newer = JsonParser.parseString(base.toString().replace("\"" + look.art() + "\"", "\"adapt:item/paper_97\""))
        .getAsJsonObject();
    Map<String, byte[]> files = new TreeMap<>();
    files.put("pack.mcmeta", ("{\"pack\":{\"description\":\"t\",\"min_format\":84,\"max_format\":104},\"overlays\":{\"entries\":["
        + "{\"directory\":\"adapt_items_97\",\"min_format\":97,\"max_format\":104}]}}").getBytes(StandardCharsets.UTF_8));
    files.put("assets/minecraft/items/paper.json", base.toString().getBytes(StandardCharsets.UTF_8));
    files.put("adapt_items_97/assets/minecraft/items/paper.json", newer.toString().getBytes(StandardCharsets.UTF_8));
    BridgePack.Own own = BridgePack.own(PackArtifact.of(NeighborFixtures.zip(files)));

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor("ItemsAdder", Map.of("paper", THEIRS))));

    Map<String, String> bridge = files(built.artifact());
    assertThat(bridge).containsOnlyKeys("assets/minecraft/items/paper.json", "adapt_items_97/assets/minecraft/items/paper.json", "pack.mcmeta");
    JsonObject overlay = JsonParser.parseString(bridge.get("pack.mcmeta")).getAsJsonObject().getAsJsonObject("overlays")
        .getAsJsonArray("entries").get(0).getAsJsonObject();
    assertThat(overlay.get("directory").getAsString()).isEqualTo("adapt_items_97");
    assertThat(overlay.get("min_format").getAsInt()).isEqualTo(97);
    assertThat(overlay.get("max_format").getAsInt()).isEqualTo(104);
    JsonArray entries = JsonParser.parseString(bridge.get("adapt_items_97/assets/minecraft/items/paper.json")).getAsJsonObject()
        .getAsJsonObject("model").getAsJsonArray("entries");
    assertThat(model(entries, look.number()).getAsJsonObject().get("model").getAsString()).isEqualTo("adapt:item/paper_97");
    assertThat(model(entries, look.number() + 1)).isEqualTo(THEIRS.get("model"));
  }

  @Test
  void theSameInputsGiveTheSamePack() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());
    List<NeighborPacks.Contents> neighbors = List.of(neighbor("ItemsAdder", Map.of("paper", THEIRS)));

    assertThat(BridgePack.build(own, neighbors).artifact()).isEqualTo(BridgePack.build(own, neighbors).artifact());
  }

  @Test
  void withNoSharedItemThereIsNoPack() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor("Nexo", Map.of("emerald", THEIRS))));

    assertThat(built.artifact()).isNull();
    assertThat(built.shared()).isEmpty();
  }

  @Test
  void theFirstNeighbourOfTwoKeepsASharedItem() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());

    BridgePack.Built built = BridgePack.build(own,
        List.of(neighbor("CraftEngine", Map.of("paper", THEIRS)), neighbor("Nexo", Map.of("paper", THEIRS))));

    assertThat(built.shared()).extracting(BridgePack.Shared::neighbor).containsExactly("CraftEngine");
  }

  @Test
  void aNeighbourDefinitionThatAlreadyHoldsAdaptsModelsIsLeftAlone() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor("ItemsAdder", Map.of("paper", own.items().get("paper")))));

    assertThat(built.artifact()).isNull();
  }

  @Test
  void aNeighbourNumberThatIsOneOfAdaptsIsReported() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());
    int number = NeighborFixtures.looks("paper").getFirst().number();
    JsonObject clashing = JsonParser.parseString(NeighborFixtures.THEIR_PAPER.replace("\"threshold\":7", "\"threshold\":" + number))
        .getAsJsonObject();

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor("ItemsAdder", Map.of("paper", clashing))));

    assertThat(built.shared()).containsExactly(new BridgePack.Shared("paper", "ItemsAdder", true));
  }

  @Test
  void aSharedTextShaderIsTheNeighboursWithTheHudCornerAddedInItsOverlay() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());
    JsonObject meta = JsonParser.parseString("{\"overlays\":{\"entries\":[{\"directory\":\"new\",\"min_format\":88,\"max_format\":999,"
        + "\"formats\":{\"min_inclusive\":88,\"max_inclusive\":999}},"
        + "{\"directory\":\"old\",\"formats\":[18,45]},"
        + "{\"directory\":\"unused\",\"min_format\":84,\"max_format\":87}]}}").getAsJsonObject();
    NeighborPacks.Contents neighbor = new NeighborPacks.Contents("Oraxen", Path.of("Oraxen"), Map.of(),
        Map.of("new/assets/minecraft/shaders/core/text.vsh", NeighborFixtures.THEIR_SHADER,
            "old/assets/minecraft/shaders/core/rendertype_text.vsh", NeighborFixtures.THEIR_SHADER), meta);

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor));

    assertThat(built.shaders()).containsExactly("Oraxen");
    assertThat(built.unjoined()).isEmpty();
    Map<String, String> files = files(built.artifact());
    assertThat(files).containsOnlyKeys("new/assets/minecraft/shaders/core/text.vsh", "pack.mcmeta");
    String shader = files.get("new/assets/minecraft/shaders/core/text.vsh");
    assertThat(shader).contains("theirWobble(pos)").contains("vec3 adaptHudCorner(vec3 position) {")
        .contains("gl_Position = ProjMat * ModelViewMat * vec4(adaptHudMoved, 1.0);");
    assertThat(shader.indexOf("vec3 adaptHudCorner(")).isLessThan(shader.indexOf("void main()"));
    assertThat(shader.indexOf("adaptHudMoved")).isGreaterThan(shader.indexOf("texCoord0 = UV0;"));
    assertThat(shader.strip()).endsWith("}");
    assertThat(JsonParser.parseString(files.get("pack.mcmeta")).getAsJsonObject().getAsJsonObject("overlays")
        .getAsJsonArray("entries")).singleElement()
        .satisfies((JsonElement entry) -> assertThat(entry.toString())
            .isEqualTo("{\"directory\":\"new\",\"min_format\":88,\"max_format\":97}"));
  }

  @Test
  void aShaderWithoutTheVanillaNamesIsReportedAndNotBridged() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());
    NeighborPacks.Contents neighbor = new NeighborPacks.Contents("Nexo", Path.of("Nexo"), Map.of(),
        Map.of("assets/minecraft/shaders/core/text.vsh", "void main() { gl_Position = vec4(0.0); }"), new JsonObject());

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor));

    assertThat(built.artifact()).isNull();
    assertThat(built.unjoined()).containsExactly("Nexo");
  }

  @Test
  void adaptsOwnShaderInANeighbourPackIsNotJoinedAgain() {
    String function = ShaderJoin.function(NeighborFixtures.ADAPT_SHADER);

    assertThat(function).startsWith("vec3 adaptHudCorner(").endsWith("}");
    assertThat(ShaderJoin.join(NeighborFixtures.ADAPT_SHADER, function)).isNull();
  }

  private static NeighborPacks.Contents neighbor(String name, Map<String, JsonObject> items) {
    Map<String, JsonObject> paths = new TreeMap<>();
    items.forEach((String item, JsonObject definition) -> paths.put("assets/minecraft/items/" + item + ".json", definition));
    return new NeighborPacks.Contents(name, Path.of(name), paths, Map.of(), new JsonObject());
  }

  @Test
  void itemInAnOverlayIsJoinedInThatOverlay() throws IOException {
    BridgePack.Own own = BridgePack.own(NeighborFixtures.adaptPack());
    JsonObject meta = JsonParser.parseString("{\"pack\":{},\"overlays\":{\"entries\":["
        + "{\"directory\":\"modern\",\"min_format\":" + own.minFormat() + ",\"max_format\":999},"
        + "{\"directory\":\"legacy\",\"min_format\":1,\"max_format\":" + (own.minFormat() - 1) + "}]}}").getAsJsonObject();
    NeighborPacks.Contents neighbor = new NeighborPacks.Contents("ItemsAdder", Path.of("ItemsAdder"),
        Map.of("modern/assets/minecraft/items/paper.json", THEIRS, "legacy/assets/minecraft/items/paper.json", THEIRS),
        Map.of(), meta);

    BridgePack.Built built = BridgePack.build(own, List.of(neighbor));

    assertThat(built.shared()).extracting(BridgePack.Shared::item).containsExactly("paper");
    assertThat(files(built.artifact())).containsOnlyKeys("modern/assets/minecraft/items/paper.json", "pack.mcmeta");
  }

  private static JsonElement model(JsonArray entries, int threshold) {
    for (JsonElement entry : entries) {
      if (entry.getAsJsonObject().get("threshold").getAsInt() == threshold) {
        return entry.getAsJsonObject().get("model");
      }
    }
    throw new AssertionError("no entry at " + threshold);
  }

  private static Map<String, String> files(PackArtifact pack) throws IOException {
    Map<String, String> files = new HashMap<>();
    try (ZipInputStream in = new ZipInputStream(pack.open())) {
      ZipEntry entry;
      while ((entry = in.getNextEntry()) != null) {
        files.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    return files;
  }
}
