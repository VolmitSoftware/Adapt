package art.arcane.adapt;

import art.arcane.adapt.util.config.ConfigFileSupport;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptConfigTest {
    @Test
    void stockPackUsesCloudflareOnNewAndExistingServers() throws IOException {
        String cloudflare = "https://media.volmitsoftware.com/packs/adapt/Adapt.Pack.v{version}.zip";
        assertThat(new AdaptConfig().getPack().getReleaseUrl()).isEqualTo(cloudflare);
        for (String legacy : List.of("https://github.com/VolmitSoftware/Adapt/releases/download/ResourcePack/Adapt.Pack.zip",
                "https://packs.volmitsoftware.com/adapt/Adapt.Pack.v{version}.zip",
                "https://media.volmitsoftware.com/packs/adapt/Adapt.Pack.v3.0.0.zip")) {
            AdaptConfig config = TomlCodec.fromToml("[pack]\nreleaseUrl = \"" + legacy + "\"", AdaptConfig.class);
            config.normalize();
            assertThat(config.getPack().getReleaseUrl()).isEqualTo(cloudflare);
            assertThat(TomlCodec.toToml(config, "core-config")).contains(cloudflare).doesNotContain(legacy);
        }
        for (String custom : List.of("", "https://example.test/custom.zip")) {
            AdaptConfig config = TomlCodec.fromToml("[pack]\nreleaseUrl = \"" + custom + "\"", AdaptConfig.class);
            config.normalize();
            assertThat(config.getPack().getReleaseUrl()).isEqualTo(custom);
        }
    }

    @Test
    void integrationSnapshotCapacityIsBoundedAndSerialized() throws IOException {
        AdaptConfig config = new AdaptConfig();
        assertThat(config.getIntegrationSnapshotMaxMetrics()).isEqualTo(65_536);
        String canonical = TomlCodec.toToml(config, "core-config");
        assertThat(canonical).contains("integrationSnapshotMaxMetrics = 65536");
        AdaptConfig below = TomlCodec.fromToml(
            canonical.replace("integrationSnapshotMaxMetrics = 65536", "integrationSnapshotMaxMetrics = 0"),
            AdaptConfig.class);
        AdaptConfig above = TomlCodec.fromToml(
            canonical.replace("integrationSnapshotMaxMetrics = 65536", "integrationSnapshotMaxMetrics = 999999"),
            AdaptConfig.class);
        assertThat(below.getIntegrationSnapshotMaxMetrics()).isEqualTo(1);
        assertThat(above.getIntegrationSnapshotMaxMetrics()).isEqualTo(65_536);
    }

    @Test
    void defaultConfigSurvivesLoadWithoutChange() throws IOException {
        AdaptConfig defaults = new AdaptConfig();
        defaults.normalize();
        String written = TomlCodec.toToml(defaults, "core-config");

        AdaptConfig loaded = TomlCodec.fromToml(written, AdaptConfig.class);
        loaded.normalize();

        assertThat(written).contains("activityXpPressure = 0.0003\n");
        assertThat(loaded.getFarmPrevention().getActivityXpPressure()).isEqualTo(0.0003D);
        assertThat(TomlCodec.toToml(loaded, "core-config")).isEqualTo(written);
    }

    @Test
    void activatorMaterialNormalizationCachesOnlyUsableBlocks() {
        AdaptConfig config = new AdaptConfig();
        config.adaptActivatorBlock = "stone";
        config.normalize();

        assertThat(config.adaptActivatorBlock).isEqualTo("STONE");

        assertThat(AdaptConfig.activatorBlock("diamond", name -> null)).isEqualTo("BOOKSHELF");
        assertThat(AdaptConfig.activatorBlock("air", name -> "AIR")).isEqualTo("BOOKSHELF");
    }

    @Test
    void deniedMutationsKeepOnlySkillIdsAndPairsInCanonicalForm() throws Exception {
        AdaptConfig config = TomlCodec.fromToml("""
            [mutations]
            deniedMutations = ["Swords", " stealth + kitopt:tanning ", "swords+swords", "a+b+c", "+axes", ""]
            """, AdaptConfig.class);
        config.normalize();

        assertThat(config.getMutations().getDeniedMutations()).containsExactly("adapt:swords", "adapt:stealth+kitopt:tanning");
    }

    @Test
    void progressionNormalizationProducesFiniteSafeDefaults() throws Exception {
        AdaptConfig config = new AdaptConfig();
        config.experienceMaxLevel = -20;
        setDouble(config, "playerXpPerSkillLevelUpBase", -1D);
        setDouble(config, "playerXpPerSkillLevelUpLevelMultiplier", Double.POSITIVE_INFINITY);
        setDouble(config, "maxPowerScale", Double.NEGATIVE_INFINITY);
        config.normalize();

        assertThat(config.experienceMaxLevel).isOne();
        assertThat(config.getPlayerXpPerSkillLevelUpBase()).isZero();
        assertThat(config.getPlayerXpPerSkillLevelUpLevelMultiplier()).isEqualTo(44D);
        assertThat(config.getMaxPowerScale()).isEqualTo(1.6D);
    }

    @Test
    void advancementAudioControlsHaveSafeDefaultsAndRoundTrip() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.isAdvancementUnlockToasts()).isTrue();
        assertThat(config.getLevelMilestoneSoundVolume()).isEqualTo(0.175D);
        assertThat(canonical)
            .contains("advancementUnlockToasts = true")
            .contains("levelMilestoneSoundVolume = 0.175");

        AdaptConfig configured = TomlCodec.fromToml(
            canonical
                .replace("advancementUnlockToasts = true", "advancementUnlockToasts = false")
                .replace("levelMilestoneSoundVolume = 0.175", "levelMilestoneSoundVolume = 0.1"),
            AdaptConfig.class
        );

        assertThat(configured.isAdvancementUnlockToasts()).isFalse();
        assertThat(configured.getLevelMilestoneSoundVolume()).isEqualTo(0.1D);
    }

    @Test
    void advancementAudioVolumeNormalizationClampsInvalidValues() {
        assertThat(AdaptConfig.normalizeVolume(-1D, 0.35D)).isZero();
        assertThat(AdaptConfig.normalizeVolume(2D, 0.35D)).isOne();
        assertThat(AdaptConfig.normalizeVolume(Double.NaN, 0.35D)).isEqualTo(0.35D);
        assertThat(AdaptConfig.normalizeVolume(Double.POSITIVE_INFINITY, 0.35D)).isEqualTo(0.35D);
    }

    @Test
    void progressionNotificationControlsHaveIndependentDefaultsAndRoundTrip() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.isActionbarNotifyXp()).isTrue();
        assertThat(config.isActionbarNotifyLevel()).isTrue();
        assertThat(config.isActionbarNotifyMasterLevel()).isTrue();
        assertThat(config.isProgressionSoundsEnabled()).isTrue();
        assertThat(config.getActionbarXpDurationMillis()).isEqualTo(1_500L);
        assertThat(config.getActionbarLevelDurationMillis()).isEqualTo(2_500L);
        assertThat(canonical)
            .contains("actionbarNotifyXp = true")
            .contains("actionbarXpDurationMillis = 1500")
            .contains("actionbarNotifyLevel = true")
            .contains("actionbarNotifyMasterLevel = true")
            .contains("actionbarLevelDurationMillis = 2500")
            .contains("progressionSoundsEnabled = true");

        AdaptConfig configured = TomlCodec.fromToml(
            canonical
                .replace("actionbarNotifyXp = true", "actionbarNotifyXp = false")
                .replace("actionbarXpDurationMillis = 1500", "actionbarXpDurationMillis = 900")
                .replace("actionbarNotifyLevel = true", "actionbarNotifyLevel = false")
                .replace("actionbarNotifyMasterLevel = true", "actionbarNotifyMasterLevel = false")
                .replace("actionbarLevelDurationMillis = 2500", "actionbarLevelDurationMillis = 4200")
                .replace("progressionSoundsEnabled = true", "progressionSoundsEnabled = false"),
            AdaptConfig.class
        );

        assertThat(configured.isActionbarNotifyXp()).isFalse();
        assertThat(configured.isActionbarNotifyLevel()).isFalse();
        assertThat(configured.isActionbarNotifyMasterLevel()).isFalse();
        assertThat(configured.isProgressionSoundsEnabled()).isFalse();
        assertThat(configured.getActionbarXpDurationMillis()).isEqualTo(900L);
        assertThat(configured.getActionbarLevelDurationMillis()).isEqualTo(4_200L);
    }

    @Test
    void progressionNotificationDurationsClampToHudSafeBounds() throws Exception {
        AdaptConfig config = new AdaptConfig();
        setLong(config, "actionbarXpDurationMillis", 0L);
        setLong(config, "actionbarLevelDurationMillis", Long.MAX_VALUE);

        config.normalize();

        assertThat(config.getActionbarXpDurationMillis()).isEqualTo(100L);
        assertThat(config.getActionbarLevelDurationMillis()).isEqualTo(60_000L);
        assertThat(AdaptConfig.normalizePopupDuration(2_750L)).isEqualTo(2_750L);
    }

    @Test
    @DisplayName("GUI navigation returns on Escape and shows Back buttons by default")
    void guiNavigationDefaultsToEscapeBackWithVisibleButtons() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.isEscClosesAllGuis()).isFalse();
        assertThat(config.isGuiBackButton()).isTrue();
        assertThat(canonical)
            .contains("escClosesAllGuis = false")
            .contains("guiBackButton = true");

        AdaptConfig configured = TomlCodec.fromToml(
            canonical
                .replace("escClosesAllGuis = false", "escClosesAllGuis = true")
                .replace("guiBackButton = true", "guiBackButton = false"),
            AdaptConfig.class
        );

        assertThat(configured.isEscClosesAllGuis()).isTrue();
        assertThat(configured.isGuiBackButton()).isFalse();
    }

    @Test
    @DisplayName("inspired popup config is disabled by default and replaces the old always-on key")
    void inspiredPopupConfigMigratesToQuietDefaults() throws IOException {
        String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");

        assertThat(canonical)
            .contains("inspiredPopupEnabled = false")
            .contains("inspiredCooldownMillis = 300000")
            .doesNotContain("inspiredNotifyEnabled");

        String establishedConfig = canonical.replace(
            "inspiredPopupEnabled = false",
            "inspiredNotifyEnabled = true"
        );
        AdaptConfig migrated = TomlCodec.fromToml(establishedConfig, AdaptConfig.class);
        String rewritten = TomlCodec.toToml(migrated, "core-config");

        assertThat(migrated.getXpIntegrity().isInspiredPopupEnabled()).isFalse();
        assertThat(migrated.getXpIntegrity().getInspiredCooldownMillis()).isEqualTo(300000L);
        assertThat(rewritten)
            .contains("inspiredPopupEnabled = false")
            .doesNotContain("inspiredNotifyEnabled");
    }

    @Test
    void overchargeStrengthHasADefaultAndNormalizes() throws IOException {
        assertThat(new AdaptConfig().getMutations().getOverchargeStrength()).isEqualTo(1.5D);

        String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
        AdaptConfig loaded = TomlCodec.fromToml(canonical.replace("overchargeStrength = 1.5", "overchargeStrength = 9.0"),
            AdaptConfig.class);
        loaded.normalize();

        assertThat(loaded.getMutations().getOverchargeStrength()).isEqualTo(4D);
    }

    @Test
    @DisplayName("skills gui only lists progressed skills until the show-all key is enabled")
    void skillsGuiShowAllDefaultsToOff() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.isGuiShowAllSkills()).isFalse();
        assertThat(canonical).contains("guiShowAllSkills = false");

        AdaptConfig enabled = TomlCodec.fromToml(
            canonical.replace("guiShowAllSkills = false", "guiShowAllSkills = true"),
            AdaptConfig.class
        );

        assertThat(enabled.isGuiShowAllSkills()).isTrue();
    }

    @Test
    void vaultLearningEconomyIsOptionalByDefault() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.getLearningEconomy().isEnabled()).isFalse();
        assertThat(config.getLearningEconomy().getMoneyPerKnowledge()).isEqualTo(1D);
        assertThat(config.getLearningEconomy().getRefundPercent()).isEqualTo(100D);
        assertThat(canonical)
            .contains("[learningEconomy]")
            .contains("enabled = false")
            .contains("moneyPerKnowledge = 1.0")
            .contains("refundPercent = 100.0");
    }

    @Test
    @DisplayName("permission xp multipliers ship disabled with an empty node table")
    void permissionXpMultipliersShipDisabledAndEmpty() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.getPermissionXpMultipliers().isEnabled()).isFalse();
        assertThat(config.getPermissionXpMultipliers().getMultipliers()).isEmpty();
        assertThat(canonical)
            .contains("[permissionXpMultipliers]")
            .contains("[permissionXpMultipliers.multipliers]");
    }

    @Test
    @DisplayName("configured permission xp multiplier nodes survive a toml round trip")
    void permissionXpMultiplierNodesSurviveTomlRoundTrip() throws IOException {
        String raw = TomlCodec.toToml(new AdaptConfig(), "core-config")
            .replace("[permissionXpMultipliers.multipliers]",
                "[permissionXpMultipliers.multipliers]\n\"adapt.xpmultiplier.vip\" = 1.5\n\"adapt.xpmultiplier.mvp\" = 2.0");

        AdaptConfig parsed = TomlCodec.fromToml(raw, AdaptConfig.class);
        AdaptConfig restored = TomlCodec.fromToml(TomlCodec.toToml(parsed, "core-config"), AdaptConfig.class);

        assertThat(restored.getPermissionXpMultipliers().getMultipliers())
            .containsEntry("adapt.xpmultiplier.vip", 1.5D)
            .containsEntry("adapt.xpmultiplier.mvp", 2.0D);
    }

    @Test
    @DisplayName("permission xp multiplier stacking is off by default")
    void permissionXpMultiplierStackingIsOffByDefault() throws IOException {
        AdaptConfig config = new AdaptConfig();

        assertThat(config.getPermissionXpMultipliers().isStack()).isFalse();

        AdaptConfig stacked = TomlCodec.fromToml(
            "[permissionXpMultipliers]\nenabled = true\nstack = true\n",
            AdaptConfig.class
        );

        assertThat(stacked.getPermissionXpMultipliers().isStack()).isTrue();
    }

    @Test
    @DisplayName("storage toggles live in their own sql and redis sections")
    void storageTogglesLiveInTheirOwnSections() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.getSql().getMode()).isEqualTo(AdaptConfig.SqlSettings.Mode.SQLITE);
        assertThat(config.getRedis().isEnabled()).isFalse();
        assertThat(config.getSql().getPort()).isEqualTo(3306);
        assertThat(config.getSql().getSecondsCheckverify()).isEqualTo(30);
        assertThat(canonical)
            .contains("[sql]")
            .contains("[redis]")
            .contains("secondsCheckverify = 30")
            .doesNotContain("useSql")
            .doesNotContain("useRedis")
            .doesNotContain("sqlSecondsCheckverify");

        AdaptConfig configured = TomlCodec.fromToml(
            "[sql]\nmode = \"MYSQL\"\nsecondsCheckverify = 45\n\n[redis]\nenabled = true\n",
            AdaptConfig.class
        );

        assertThat(configured.getSql().getMode()).isEqualTo(AdaptConfig.SqlSettings.Mode.MYSQL);
        assertThat(configured.getSql().getSecondsCheckverify()).isEqualTo(45);
        assertThat(configured.getSql().getHost()).isEqualTo("localhost");
        assertThat(configured.getRedis().isEnabled()).isTrue();
        assertThat(configured.getRedis().getPort()).isEqualTo(6379);
        assertThat(TomlCodec.toToml(configured, "core-config"))
            .contains("secondsCheckverify = 45");
    }

    @Test
    @DisplayName("the gui section ships empty customization tables")
    void guiSectionShipsEmptyCustomizationTables() throws IOException {
        AdaptConfig config = new AdaptConfig();
        String canonical = TomlCodec.toToml(config, "core-config");

        assertThat(config.getGui().getSkillsGuiRows()).isZero();
        assertThat(config.getGui().getSkillIcons()).isEmpty();
        assertThat(config.getGui().getAdaptationIcons()).isEmpty();
        assertThat(config.getGui().getSkillOrder()).isEmpty();
        assertThat(config.getGui().getAdaptationOrder()).isEmpty();
        assertThat(canonical)
            .contains("[gui]")
            .contains("skillsGuiRows = 0")
            .contains("skillOrder = []")
            .contains("[gui.skillIcons]")
            .contains("[gui.adaptationIcons]")
            .contains("[gui.adaptationOrder]");
    }

    @Test
    @DisplayName("gui icon and ordering entries survive a toml round trip")
    void guiCustomizationEntriesSurviveTomlRoundTrip() throws IOException {
        String raw = TomlCodec.toToml(new AdaptConfig(), "core-config")
            .replace("skillsGuiRows = 0", "skillsGuiRows = 4")
            .replace("skillOrder = []", "skillOrder = [\"mining\", \"axe\"]")
            .replace("[gui.skillIcons]", "[gui.skillIcons]\n\"mining\" = \"DIAMOND_PICKAXE\"")
            .replace("[gui.adaptationIcons]", "[gui.adaptationIcons]\n\"mining-vein\" = \"GOLD_INGOT\"")
            .replace("[gui.adaptationOrder]", "[gui.adaptationOrder]\n\"mining\" = [\"mining-vein\", \"mining-blind\"]");

        AdaptConfig parsed = TomlCodec.fromToml(raw, AdaptConfig.class);
        AdaptConfig restored = TomlCodec.fromToml(TomlCodec.toToml(parsed, "core-config"), AdaptConfig.class);

        assertThat(restored.getGui().getSkillsGuiRows()).isEqualTo(4);
        assertThat(restored.getGui().getSkillOrder()).containsExactly("mining", "axe");
        assertThat(restored.getGui().getSkillIcons()).containsEntry("mining", "DIAMOND_PICKAXE");
        assertThat(restored.getGui().getAdaptationIcons()).containsEntry("mining-vein", "GOLD_INGOT");
        assertThat(restored.getGui().getAdaptationOrder())
            .containsEntry("mining", List.of("mining-vein", "mining-blind"));
    }

    private static void setDouble(AdaptConfig config, String fieldName, double value) throws Exception {
        Field field = AdaptConfig.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setDouble(config, value);
    }

    private static void setLong(AdaptConfig config, String fieldName, long value) throws Exception {
        Field field = AdaptConfig.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setLong(config, value);
    }
}
