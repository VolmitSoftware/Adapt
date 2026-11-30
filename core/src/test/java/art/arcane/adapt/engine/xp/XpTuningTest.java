package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class XpTuningTest extends AdaptTestBase {
  private static final String LINE = "adapt:pickaxes";
  private static final FakeWorld WORLD = new FakeWorld("world");

  @Test
  void defaultConfigScalesNothingAndFollowsTheGlobalSwitch() throws Exception {
    XpTuning tuning = XpTuning.resolve(LINE, new SkillConfig());
    assertThat(tuning.scale("adapt:pickaxes:mine")).isEqualTo(1D);
    AdaptConfig previous = install(TomlCodec.fromToml("", AdaptConfig.class));
    try {
      for (XpProtection protection : XpProtection.values()) {
        assertThat(tuning.protects(protection)).as("%s", protection).isTrue();
      }
      install(TomlCodec.fromToml("xpProtections = false\n", AdaptConfig.class));
      for (XpProtection protection : XpProtection.values()) {
        assertThat(tuning.protects(protection)).as("%s", protection).isFalse();
      }
    } finally {
      install(previous);
    }
  }

  @Test
  void skillOverrideBeatsTheGlobalSwitchBothWays() throws Exception {
    FakeLiving spawnerMob = new FakeLiving(Id.minecraft("zombie"), new Loc(WORLD, 0D, 64D, 0D));
    MobOrigin.record(spawnerMob, CreatureSpawnEvent.Reason.SPAWNER);
    AdaptConfig previous = install(TomlCodec.fromToml("", AdaptConfig.class));
    try {
      SkillConfig off = new SkillConfig();
      off.xpProtections.freshness = "off";
      off.xpProtections.spawnedMobs = "OFF";
      off.xpProtections.combatBudget = "off";
      withTuning(off, () -> {
        assertThat(freshnessAfterAward()).isEqualTo(1D);
        assertThat(MobOrigin.isFarmed(XpTuning.of(LINE), spawnerMob)).isFalse();
        assertThat(combatPaidTwice()).isEqualTo(40D);
        assertThat(XpTuning.of(LINE).protects(XpProtection.EARNING_LIMITS)).isTrue();
      });
      assertThat(freshnessAfterAward()).isLessThan(1D);
      assertThat(MobOrigin.isFarmed(XpTuning.of(LINE), spawnerMob)).isTrue();

      install(TomlCodec.fromToml("xpProtections = false\n", AdaptConfig.class));
      SkillConfig on = new SkillConfig();
      on.xpProtections.all = "on";
      on.xpProtections.combatBudget = "off";
      withTuning(on, () -> {
        assertThat(freshnessAfterAward()).isLessThan(1D);
        assertThat(MobOrigin.isFarmed(XpTuning.of(LINE), spawnerMob)).isTrue();
        assertThat(combatPaidTwice()).isEqualTo(40D);
        assertThat(XpTuning.of(LINE).protects(XpProtection.UPGRADE_XP_CAP)).isTrue();
      });
      assertThat(freshnessAfterAward()).isEqualTo(1D);
      assertThat(MobOrigin.isFarmed(XpTuning.of(LINE), spawnerMob)).isFalse();
    } finally {
      install(previous);
    }
  }

  @Test
  void protectionOverrideCapsCombatXpWhileGlobalIsOff() throws Exception {
    AdaptConfig previous = install(TomlCodec.fromToml("xpProtections = false\n", AdaptConfig.class));
    try {
      assertThat(combatPaidTwice()).isEqualTo(40D);
      SkillConfig on = new SkillConfig();
      on.xpProtections.combatBudget = "on";
      withTuning(on, () -> assertThat(combatPaidTwice()).isEqualTo(20D));
    } finally {
      install(previous);
    }
  }

  @Test
  void sourcesAreNamedByTheirKeyAdaptationPathOrGeneral() {
    XpTuning tuning = XpTuning.resolve(LINE, new SkillConfig());
    assertThat(tuning.sourceName("adapt:pickaxes:mine")).isEqualTo("mine");
    assertThat(tuning.sourceName("adapt:pickaxes:combat:zombie")).isEqualTo("combat");
    assertThat(tuning.sourceName("adaptation:adapt:pickaxe-veinminer:use")).isEqualTo("pickaxe-veinminer");
    assertThat(tuning.sourceName("skill:adapt:pickaxes:general")).isEqualTo("general");
    assertThat(tuning.sourceName("adapt:pickaxes2:mine")).isEqualTo("adapt:pickaxes2:mine");
  }

  @Test
  void invalidValuesFallBackToDefaults() throws Exception {
    SkillConfig config = new SkillConfig();
    config.xpMultiplier = Double.NaN;
    config.xpSources.put("mine", -4D);
    config.xpProtections.novelty = "sometimes";
    XpTuning tuning = XpTuning.resolve(LINE, config);
    assertThat(tuning.scale("adapt:pickaxes:combat")).isEqualTo(1D);
    assertThat(tuning.scale("adapt:pickaxes:mine")).isZero();
    AdaptConfig previous = install(TomlCodec.fromToml("", AdaptConfig.class));
    try {
      assertThat(tuning.protects(XpProtection.NOVELTY)).isTrue();
    } finally {
      install(previous);
    }
  }

  @Test
  void skillConfigTomlRoundTripsTheTuningKeys() throws Exception {
    SkillConfig config = TomlCodec.fromToml("""
        xpMultiplier = 0.5
        [xpSources]
        mine = 0.0
        [xpProtections]
        placedBlocks = "off"
        """, SkillConfig.class);
    assertThat(config.xpMultiplier).isEqualTo(0.5D);
    assertThat(config.xpSources).containsEntry("mine", 0D);
    assertThat(config.xpProtections.placedBlocks).isEqualTo("off");
    assertThat(config.xpProtections.freshness).isEqualTo("inherit");
    String written = TomlCodec.toToml(new SkillConfig(), "skill:test");
    assertThat(written).contains("xpMultiplier").contains("[xpProtections]").contains("upgradeXpCap = \"inherit\"")
        .contains("repeatBlocks = \"inherit\"");
  }

  private static double freshnessAfterAward() {
    PlayerSkillLine line = new PlayerSkillLine();
    line.setLine(LINE);
    line.award(null, XpAward.gameplay(50D, "adapt:pickaxes:mine"), 50D, new XpEarnings());
    return line.getFreshness();
  }

  private static double combatPaidTwice() {
    CombatXpLedger ledger = new CombatXpLedger();
    UUID victim = UUID.randomUUID();
    long now = System.currentTimeMillis();
    return ledger.claim(LINE, victim, 20D, 20D, now) + ledger.claim(LINE, victim, 20D, 20D, now + 1L);
  }

  private static void withTuning(SkillConfig config, Runnable check) {
    XpTuning tuning = XpTuning.apply(LINE, config);
    try {
      check.run();
    } finally {
      XpTuning.forget(LINE, tuning);
    }
  }

  private static AdaptConfig install(AdaptConfig config) throws ReflectiveOperationException {
    Field field = AdaptConfig.class.getDeclaredField("config");
    field.setAccessible(true);
    AdaptConfig previous = (AdaptConfig) field.get(null);
    field.set(null, config);
    return previous;
  }
}
