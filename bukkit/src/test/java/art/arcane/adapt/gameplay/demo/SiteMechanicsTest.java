package art.arcane.adapt.gameplay.demo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SiteMechanicsTest {
    @Test
    void journalKeysRoundTripEveryWorldCell() {
        Random random = new Random(9L);
        int[][] edges = {{0, 0, 0}, {-1, -1, -1}, {30_000_000, 319, -30_000_000}, {-30_000_000, -64, 30_000_000}, {1328, 74, 1844}};
        for (int[] cell : edges) {
            long key = SiteJournal.pack(cell[0], cell[1], cell[2]);
            assertThat(new int[] {SiteJournal.unpackX(key), SiteJournal.unpackY(key), SiteJournal.unpackZ(key)}).containsExactly(cell);
        }
        for (int sample = 0; sample < 10_000; sample++) {
            int x = random.nextInt(60_000_001) - 30_000_000;
            int y = random.nextInt(2048) - 1024;
            int z = random.nextInt(60_000_001) - 30_000_000;
            long key = SiteJournal.pack(x, y, z);
            assertThat(SiteJournal.unpackX(key)).isEqualTo(x);
            assertThat(SiteJournal.unpackY(key)).isEqualTo(y);
            assertThat(SiteJournal.unpackZ(key)).isEqualTo(z);
        }
    }

    @Test
    void sightlineVerdicts() {
        assertThat(Sightline.verdict(true, -1, 10)).isEqualTo(Sightline.Kind.BURIED);
        assertThat(Sightline.verdict(false, -1, 10)).isEqualTo(Sightline.Kind.CLEAR);
        assertThat(Sightline.verdict(false, 9.6, 10)).isEqualTo(Sightline.Kind.CLEAR);
        assertThat(Sightline.verdict(false, 9.4, 10)).isEqualTo(Sightline.Kind.BLOCKED);
        assertThat(Sightline.verdict(false, 0, 10)).isEqualTo(Sightline.Kind.BLOCKED);
    }

    @Test
    void digestIsTheHeaderThenOneLinePerCell() throws Exception {
        DemoSite site = DemoSites.FLAT.withAnchor(new DemoSite.Cell(10, 64, -5));
        DemoSite.Box volume = new DemoSite.Box(9, 63, -6, 10, 63, -6);
        String header = SiteSnapshot.header(SiteSnapshot.DIGEST_VERSION, site, volume);
        assertThat(header).isEqualTo("adapt-site-digest/1 flat minecraft:overworld 10 64 -5 9 63 -6 10 63 -6\n");
        List<String> palette = List.of("minecraft:grass_block[snowy=false]", "minecraft:air");
        String digest = SiteSnapshot.hash(header, palette, new int[] {0, 1});
        MessageDigest expected = MessageDigest.getInstance("SHA-256");
        expected.update((header + "minecraft:grass_block[snowy=false]\nminecraft:air\n").getBytes(StandardCharsets.UTF_8));
        assertThat(digest).isEqualTo(HexFormat.of().formatHex(expected.digest()));
        assertThat(SiteSnapshot.hash(header, palette, new int[] {1, 0})).isNotEqualTo(digest);
    }

    @Test
    void flatSiteMatchesTheContract() {
        assertThat(DemoSites.FLAT.box()).isEqualTo(new DemoSite.Box(-15, -3, -60, 15, 32, 10));
        assertThat(DemoSites.FLAT.margin()).isZero();
        assertThat(DemoSites.FLAT.homePad().rect()).isEqualTo(new DemoSite.Rect(-15, -60, 15, 10));
        assertThat(DemoSites.FLAT.homePad().clear()).isEqualTo(32);
        assertThat(DemoSites.FLAT.snapshotVolume()).isEqualTo(new DemoSite.Box(-15, -7, -60, 15, 36, 10));
    }
}
