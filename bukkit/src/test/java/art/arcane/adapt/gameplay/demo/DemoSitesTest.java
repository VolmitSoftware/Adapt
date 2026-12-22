package art.arcane.adapt.gameplay.demo;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DemoSitesTest {
    private static final Path SITES = locate();
    private static final long SEED = 5015990014399265665L;

    private static Path locate() {
        Path here = Path.of("").toAbsolutePath();
        for (Path dir = here; dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve("bukkit/src/test/gameplay/fixture/resources/demo-sites");
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            Path inModule = dir.resolve("src/test/gameplay/fixture/resources/demo-sites");
            if (Files.isDirectory(inModule)) {
                return inModule;
            }
        }
        throw new IllegalStateException("demo-sites not found from " + here);
    }

    private static Function<String, byte[]> disk(Map<String, byte[]> overrides) {
        return path -> {
            if (overrides.containsKey(path)) {
                return overrides.get(path);
            }
            try {
                Path file = SITES.resolve(path.substring(DemoSites.FOLDER.length()));
                return Files.isRegularFile(file) ? Files.readAllBytes(file) : null;
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        };
    }

    private static JsonObject site(String id) throws IOException {
        return JsonParser.parseString(Files.readString(SITES.resolve(id + ".json"))).getAsJsonObject();
    }

    private static Map<String, byte[]> override(String id, JsonObject json) {
        Map<String, byte[]> overrides = new HashMap<>();
        overrides.put(DemoSites.FOLDER + id + ".json", json.toString().getBytes(StandardCharsets.UTF_8));
        return overrides;
    }

    @Test
    void theShippedCatalogIsValid() {
        DemoSites sites = DemoSites.load(disk(Map.of()), null);
        assertThat(sites.problems()).isEmpty();
        assertThat(sites.sites()).hasSize(21);
        assertThat(sites.config().seed()).isEqualTo(SEED);
        assertThat(sites.find("meadow-plains").orElseThrow().homePad().rect()).isEqualTo(new DemoSite.Rect(-10, -30, 10, 8));
    }

    @Test
    void sitesSha256HashesWorldJsonThenEachSiteInListOrder() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes(Files.readAllBytes(SITES.resolve("world.json")));
        JsonArray ids = JsonParser.parseString(Files.readString(SITES.resolve("world.json"))).getAsJsonObject().getAsJsonArray("sites");
        for (int index = 0; index < ids.size(); index++) {
            String id = ids.get(index).getAsString();
            bytes.writeBytes((id + "\n").getBytes(StandardCharsets.UTF_8));
            bytes.writeBytes(Files.readAllBytes(SITES.resolve(id + ".json")));
            bytes.writeBytes("\n".getBytes(StandardCharsets.UTF_8));
        }
        String expected = DemoSites.sha256(bytes.toByteArray());
        assertThat(DemoSites.load(disk(Map.of()), null).sitesSha256()).isEqualTo(expected).matches("[0-9a-f]{64}");
    }

    @Test
    void aSetListedTwiceIsRefused() throws IOException {
        JsonObject road = site("road");
        road.getAsJsonArray("sets").add("pickaxe-vein");
        DemoSites sites = DemoSites.load(disk(override("road", road)), null);
        assertThat(sites.valid()).isFalse();
        assertThat(sites.problems()).anyMatch(problem -> problem.contains("set pickaxe-vein is listed by both"));
    }

    @Test
    void anOpenSetInSiteSetsIsRefused() throws IOException {
        JsonObject road = site("road");
        road.getAsJsonArray("sets").add("arena");
        assertThat(DemoSites.load(disk(override("road", road)), null).problems()).anyMatch(problem -> problem.contains("open set arena"));
    }

    @Test
    void registeredSetsMustBeHostedAndHostedSetsRegistered() {
        List<String> registered = new ArrayList<>(List.of("arena", "sparring", "taming-field", "a-set-nobody-hosts"));
        DemoSites sites = DemoSites.load(disk(Map.of()), registered);
        assertThat(sites.problems()).anyMatch(problem -> problem.equals("registered set a-set-nobody-hosts is hosted by no site"));
        assertThat(sites.problems()).anyMatch(problem -> problem.contains("runway of road is not a registered demo set"));
    }

    @Test
    void aPenCloserThan26BlocksToTheBoxIsRefused() throws IOException {
        JsonObject meadow = site("meadow-plains");
        JsonArray rect = meadow.getAsJsonArray("pens").get(0).getAsJsonObject().getAsJsonArray("rect");
        rect.set(2, new com.google.gson.JsonPrimitive(-41));
        assertThat(DemoSites.load(disk(override("meadow-plains", meadow)), null).problems())
                .anyMatch(problem -> problem.contains("pen pasture-west is 25 blocks from the box"));
    }

    @Test
    void sitesCloserThanTheSpacingAreRefused() throws IOException {
        JsonObject road = site("road");
        JsonArray anchor = new JsonArray();
        anchor.add(1750);
        anchor.add(69);
        anchor.add(2142);
        road.add("anchor", anchor);
        assertThat(DemoSites.load(disk(override("road", road)), null).problems())
                .anyMatch(problem -> problem.contains("road") && problem.contains("apart, less than 150"));
    }

    @Test
    void geometryRulesOfOneFile() throws IOException {
        JsonObject quarry = site("quarry");
        quarry.add("box", JsonParser.parseString("[1, -6, -16, 16, 28, 12]"));
        quarry.addProperty("margin", 20);
        quarry.add("night", JsonParser.parseString("{\"time\": 6000, \"lights\": false}"));
        List<String> problems = new ArrayList<>();
        assertThat(DemoSite.parse("quarry", quarry, problems)).isNull();
        assertThat(problems).anyMatch(problem -> problem.contains("box does not contain (0, 0, 0)"));
        assertThat(problems).anyMatch(problem -> problem.contains("margin 20"));
        assertThat(problems).anyMatch(problem -> problem.contains("night time 6000"));
        assertThat(problems).anyMatch(problem -> problem.contains("lies outside the box"));
    }

    @Test
    void aNetherSiteHasNoNight() throws IOException {
        JsonObject crimson = site("crimson");
        crimson.add("night", JsonParser.parseString("{\"time\": 18000, \"lights\": false}"));
        List<String> problems = new ArrayList<>();
        DemoSite.parse("crimson", crimson, problems);
        assertThat(problems).anyMatch(problem -> problem.contains("Nether night must be null"));
    }

    @Test
    void volumesFollowTheContract() {
        DemoSite quarry = DemoSites.load(disk(Map.of()), null).find("quarry").orElseThrow();
        assertThat(quarry.snapshotVolume()).isEqualTo(new DemoSite.Box(-28, -10, -28, 28, 32, 30));
        assertThat(quarry.ringBounds()).isEqualTo(new DemoSite.Box(-32, -14, -32, 32, 36, 34));
        assertThat(quarry.sweepVolume()).isEqualTo(new DemoSite.Box(-60, -18, -60, 60, 48, 62));
        assertThat(DemoSite.workZone(quarry.homePad())).isEqualTo(new DemoSite.Box(-7, -4, -4, 8, 8, 9));
    }

    @Test
    void boxIndexRunsXThenZThenY() {
        DemoSite.Box box = new DemoSite.Box(-1, 10, -1, 1, 11, 0);
        assertThat(box.index(-1, 10, -1)).isZero();
        assertThat(box.index(0, 10, -1)).isEqualTo(1);
        assertThat(box.index(-1, 10, 0)).isEqualTo(3);
        assertThat(box.index(-1, 11, -1)).isEqualTo(6);
        assertThat(box.index(1, 11, 0)).isEqualTo((int) box.volume() - 1);
    }

    @Test
    void rectDistanceIsTheChebyshevGap() {
        DemoSite.Rect box = new DemoSite.Rect(-16, -32, 16, 12);
        assertThat(new DemoSite.Rect(-60, -34, -46, -14).distance(box)).isEqualTo(30);
        assertThat(new DemoSite.Rect(0, 0, 4, 4).distance(box)).isZero();
        assertThat(new DemoSite.Rect(40, 40, 50, 50).distance(box)).isEqualTo(28);
    }

    @Test
    void dresserSeedIsTheFirstEightBytesOfTheSha256() {
        assertThat(DemoSites.dresserSeed(SEED, "quarry")).isEqualTo(651444867554121428L);
        assertThat(DemoSites.dresserSeed(SEED, "meadow-plains")).isEqualTo(-9060414896927334949L);
        assertThat(DemoSites.dresserSeed(-1L, "x")).isEqualTo(2944804684400440491L);
    }

    @Test
    void dresserClassNamesArePascalCase() {
        assertThat(SiteDresser.className("meadow-plains")).isEqualTo("art.arcane.adapt.gameplay.demo.sites.MeadowPlainsDresser");
        assertThat(SiteDresser.className("cave")).isEqualTo("art.arcane.adapt.gameplay.demo.sites.CaveDresser");
        assertThat(SiteDresser.className("soul-valley")).isEqualTo("art.arcane.adapt.gameplay.demo.sites.SoulValleyDresser");
    }

    @Test
    void stableIndexMatchesSitesPy() {
        assertThat(List.of("arena", "sparring", "taming-field", "sheets/agility.json#x").stream()
                .map(text -> DemoSite.stableIndex(text, 4)).toList()).containsExactly(2, 2, 2, 0);
        assertThat(DemoSite.stableIndex("anything", 1)).isZero();
    }

    private static JsonObject meadowWithViewpoints() throws IOException {
        JsonObject meadow = site("meadow-plains");
        JsonArray only = new JsonArray();
        only.add(meadow.getAsJsonArray("viewpoints").get(0));
        meadow.add("viewpoints", only);
        meadow.getAsJsonArray("pads").add(JsonParser.parseString("{\"rect\": [12, -20, 14, -10], \"y\": 2, \"clear\": 8, \"medium\": \"air\"}"));
        meadow.getAsJsonArray("viewpoints").add(JsonParser.parseString("{\"id\": \"east\", \"at\": [13, 2, -15], \"hashed\": true, \"cameraBands\": []}"));
        meadow.getAsJsonArray("viewpoints").add(JsonParser.parseString("{\"id\": \"pen\", \"at\": [-5, 0, -10], \"hashed\": false, \"cameraBands\": []}"));
        meadow.add("assign", JsonParser.parseString("{\"taming-yard\": \"pen\"}"));
        return meadow;
    }

    @Test
    void aSetIsAssignedByTheSiteFileThenTheEntryKeyThenItsName() throws IOException {
        DemoSites sites = DemoSites.load(disk(override("meadow-plains", meadowWithViewpoints())), null);
        assertThat(sites.problems()).isEmpty();
        DemoSite meadow = sites.find("meadow-plains").orElseThrow();
        assertThat(meadow.assignment("taming-yard", "k", false)).isEqualTo(new DemoSite.Assignment(meadow.viewpoint("pen"), "site"));
        List<String> hashed = List.of("home", "east");
        assertThat(meadow.assignment("arena", "sheets/agility.json#x", true).viewpoint().id())
                .isEqualTo(hashed.get(DemoSite.stableIndex("sheets/agility.json#x", 2)));
        assertThat(meadow.assignment("arena", "sheets/agility.json#x", true).by()).isEqualTo("entry");
        assertThat(meadow.assignment("arena", null, true).by()).isEqualTo("set");
        assertThat(meadow.assignment("hunter-duel", "k", false).viewpoint().id()).isEqualTo(hashed.get(DemoSite.stableIndex("hunter-duel", 2)));
        assertThat(meadow.homeViewpoint().id()).isEqualTo("home");
        assertThat(meadow.cameraBands()).isEqualTo(meadow.homeViewpoint().cameraBands());
    }

    @Test
    void aSpreadSetIsAssignedByItsEntryKey() throws IOException {
        JsonObject file = meadowWithViewpoints();
        file.add("spread", JsonParser.parseString("[\"hunter-duel\"]"));
        DemoSites sites = DemoSites.load(disk(override("meadow-plains", file)), null);
        assertThat(sites.problems()).isEmpty();
        DemoSite meadow = sites.find("meadow-plains").orElseThrow();
        List<String> hashed = List.of("home", "east");
        DemoSite.Assignment byKey = meadow.assignment("hunter-duel", "sheets/hunter.json#x", false);
        assertThat(byKey.viewpoint().id()).isEqualTo(hashed.get(DemoSite.stableIndex("sheets/hunter.json#x", 2)));
        assertThat(byKey.by()).isEqualTo("entry");
        assertThat(meadow.assignment("hunter-duel", null, false).by()).isEqualTo("set");
    }

    @Test
    void spreadRulesAreChecked() throws IOException {
        JsonObject assigned = meadowWithViewpoints();
        assigned.add("spread", JsonParser.parseString("[\"taming-yard\"]"));
        assertThat(String.join("\n", DemoSites.load(disk(override("meadow-plains", assigned)), null).problems()))
                .contains("spread taming-yard is also assigned to a viewpoint");
        JsonObject unhosted = meadowWithViewpoints();
        unhosted.add("spread", JsonParser.parseString("[\"arena\"]"));
        assertThat(String.join("\n", DemoSites.load(disk(override("meadow-plains", unhosted)), null).problems()))
                .contains("meadow-plains: spread arena is not hosted by the site");
    }

    @Test
    void viewpointRulesAreChecked() throws IOException {
        JsonObject meadow = meadowWithViewpoints();
        JsonArray viewpoints = meadow.getAsJsonArray("viewpoints");
        viewpoints.get(0).getAsJsonObject().add("at", JsonParser.parseString("[1, 0, 0]"));
        viewpoints.get(0).getAsJsonObject().addProperty("hashed", false);
        viewpoints.get(1).getAsJsonObject().addProperty("hashed", false);
        viewpoints.get(1).getAsJsonObject().add("at", JsonParser.parseString("[13, 0, -15]"));
        viewpoints.get(2).getAsJsonObject().add("cameraBands", JsonParser.parseString("[{\"rect\": [90, 0, 100, 4], \"y\": [1, 3]}]"));
        meadow.add("assign", JsonParser.parseString("{\"taming-yard\": \"moon\", \"pickaxe-vein\": \"home\"}"));
        List<String> problems = DemoSites.load(disk(override("meadow-plains", meadow)), null).problems();
        assertThat(problems).anyMatch(problem -> problem.contains("the first viewpoint must be at [0, 0, 0]"));
        assertThat(problems).anyMatch(problem -> problem.contains("no viewpoint is hashed"));
        assertThat(problems).anyMatch(problem -> problem.contains("viewpoint east at Cell[x=13, y=0, z=-15] does not stand on a pad"));
        assertThat(problems).anyMatch(problem -> problem.contains("viewpoint pen camera band"));
        assertThat(problems).anyMatch(problem -> problem.contains("names viewpoint moon"));
    }

    @Test
    void assignAndWallsMustNameHostedOrOpenSets() throws IOException {
        JsonObject meadow = site("meadow-plains");
        meadow.add("assign", JsonParser.parseString("{\"pickaxe-vein\": \"home\"}"));
        meadow.add("walls", JsonParser.parseString("[\"runway\", \"arena\"]"));
        List<String> problems = DemoSites.load(disk(override("meadow-plains", meadow)), null).problems();
        assertThat(problems).anyMatch(problem -> problem.equals("meadow-plains: assign pickaxe-vein is neither hosted by the site nor an open set"));
        assertThat(problems).anyMatch(problem -> problem.equals("meadow-plains: walls runway is neither hosted by the site nor an open set"));
        assertThat(problems).noneMatch(problem -> problem.contains("walls arena"));
    }

    @Test
    void templateManifestSitesAreRead() {
        String manifest = "{\"format\":1,\"sites\":{\"quarry\":{\"world\":\"minecraft:overworld\",\"anchor\":[1328,74,1844],\"digest\":\"ab\"}}}";
        Map<String, DemoSites.TemplateSite> sites = DemoSites.templateSites(manifest.getBytes(StandardCharsets.UTF_8));
        assertThat(sites.get("quarry")).isEqualTo(new DemoSites.TemplateSite("minecraft:overworld", new DemoSite.Cell(1328, 74, 1844), "ab"));
    }
}
