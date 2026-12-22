package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.sword.SwordsCrescentGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Axes, third ability: Barkblood grows a layer of bark on top of Crescent Guard with every sword kill. */
class BarkbloodTest {
  private static final double HEART = 2D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillAxes.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwordKillAddsTwoHeartsOfAbsorption() {
    learn(1);

    assertThat(kill(0.5D)).isEqualTo(2 * HEART);
  }

  @Test
  void killsStopAtTheLevelsCap() {
    learn(1);
    assertThat(kills(5)).isEqualTo(4 * HEART);

    stop();
    start();
    learn(2);
    assertThat(kills(5)).isEqualTo(6 * HEART);

    stop();
    start();
    learn(3);
    assertThat(kills(6)).isEqualTo(8 * HEART);
  }

  @Test
  void theBarkAddsToCrescentGuardInsteadOfReplacingIt() {
    learn(1);
    Kills.original(bench, "swords", SwordsCrescentGuard.ID, SwordsCrescentGuard.class, 1);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    double crescent = bench.player.absorption();
    bench.advance(1);

    assertThat(crescent).isGreaterThan(0D);
    assertThat(bench.player.absorption()).isEqualTo(crescent + 2 * HEART);
  }

  @Test
  void barkHidesLogStacksCountTowardTheCap() {
    learn(1);
    AxeBarkHide bark = Kills.original(bench, "axes", AxeBarkHide.ID, AxeBarkHide.class, 1);
    bark.states.put(bench.player.uuid(), new AxeBarkHide.BarkState(1, System.currentTimeMillis(), false));
    bench.player.setAbsorption(AxeBarkHide.absorptionPoints(1));

    assertThat(kills(3)).isEqualTo(2 * HEART);
  }

  @Test
  void aKillOnASpawnerMobGrowsNoBark() {
    learn(3);
    FakeLiving foe = Kills.zombie(bench, 2.5D, 0.5D);
    MobOrigin.record(foe, CreatureSpawnEvent.Reason.SPAWNER);
    Kills.kill(bench, foe);
    double crescent = bench.player.absorption();

    bench.advance(1);

    assertThat(bench.player.absorption()).isEqualTo(crescent);
  }

  @Test
  void aKillWithoutASwordGrowsNoBark() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_axe", 250));

    assertThat(kill(0.5D)).isZero();
  }

  @Test
  void theLayersFallTogetherTenSecondsAfterTheLastKill() {
    learn(3);
    double base = bench.player.absorption();
    kills(2);
    bench.advance(150);
    kill(5D);
    double held = bench.player.absorption();
    assertThat(held).isGreaterThan(base + 2 * HEART * 2);

    bench.advance(150);
    assertThat(bench.player.absorption()).isEqualTo(held);

    bench.advance(100);
    assertThat(bench.player.absorption()).isEqualTo(held - 3 * 2 * HEART);
  }

  @Test
  void refreshingACappedStackReplacesTheTimerWithoutAddingAbsorption() {
    learn(1);
    kills(5);
    double capped = bench.player.absorption();
    bench.advance(160);
    assertThat(kill(6D)).isZero();
    bench.advance(80);
    assertThat(bench.player.absorption()).isEqualTo(capped);
    bench.advance(120);
    assertThat(bench.player.absorption()).isLessThan(capped);
  }

  private void learn(int level) {
    bench.ability("swords", "axes", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "axes", AbilitySlot.THIRD, Barkblood.class)).isNotNull();
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setAttributeBase(Attributes.MAX_ABSORPTION, 100D);
  }

  /** The bark added by {@code count} kills in a row, in absorption points. */
  private double kills(int count) {
    double added = 0D;
    for (int i = 0; i < count; i++) {
      added += kill(0.5D + i);
    }
    return added;
  }

  /** One sword kill; the absorption the bark layer adds a tick after it, past what Crescent Guard grants at once. */
  private double kill(double x) {
    Kills.kill(bench, Kills.zombie(bench, 2.5D, x));
    double before = bench.player.absorption();
    bench.advance(1);
    return bench.player.absorption() - before;
  }
}
