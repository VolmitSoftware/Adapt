package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Axes, third ability: Headsman's Hew bites a share of max health out of what Death Mark cannot kill. */
class HeadsmansHewTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAxes.class));
    clock = new Clock();
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("stealth", "axes", AbilitySlot.THIRD, level);
    assertThat(bench.handler("stealth", "axes", AbilitySlot.THIRD, HeadsmansHew.class)).isNotNull();
    bench.upgrade("stealth", DeathMark.class, 1);
    bench.upgrade("axes", SunderingCleave.class, 1);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));
    PairTests.unseen(bench);
  }

  private StealthPairMob mob(String type, double health) {
    StealthPairMob mob = StealthPairMob.at(bench.world, 2.5D, SignatureBench.Y, 0.5D, type);
    mob.setAttributeBase(Attributes.MAX_HEALTH, health);
    mob.setAttributeBase(Attributes.ARMOR, 6D);
    mob.setHealth(health);
    return mob;
  }

  private double hewn(int level, String type, double health) {
    learn(level);
    StealthPairMob mob = mob(type, health);
    bench.kit.hit(bench.player, mob, 1D, false);
    bench.advance(5);
    return mob.damageTaken();
  }

  @Test
  void anUnawareCreatureOverDeathMarksCapLosesAShareOfItsMaxHealth() {
    learn(1);
    StealthPairMob ravager = mob("pillager", 100D);
    AtomicInteger deepest = new AtomicInteger();
    Subscription shreds = SunderingCleave.onShred((PlayerRef attacker, LivingRef target, int before, int after, int cap, double armor) -> {
      if (target.uuid().equals(ravager.uuid())) {
        deepest.set(Math.max(deepest.get(), after));
      }
    });

    bench.kit.hit(bench.player, ravager, 1D, false);
    bench.advance(5);
    shreds.cancel();

    assertThat(ravager.damageTaken()).isEqualTo(35D);
    assertThat(deepest.get()).as("full Sunder stacks").isEqualTo(AxesKit.sunderCap(bench.player));
  }

  @Test
  void aHigherLevelBitesDeeperUpToTheCap() {
    double first = hewn(1, "ravager", 80D);
    bench.close();
    start();
    double third = hewn(3, "ravager", 80D);
    bench.close();
    start();
    double capped = hewn(3, "ravager", 140D);

    assertThat(first).isEqualTo(28D);
    assertThat(third).isEqualTo(48D);
    assertThat(capped).isEqualTo(60D);
  }

  @Test
  void aBossTakesAFewPercentUpToItsOwnCap() {
    double first = hewn(1, "elder_guardian", 300D);
    bench.close();
    start();
    double third = hewn(3, "elder_guardian", 600D);

    assertThat(first).isEqualTo(15D);
    assertThat(third).isEqualTo(30D);
  }

  @Test
  void aCreatureHuntingYouIsLeftAlone() {
    learn(1);
    StealthPairMob ravager = mob("ravager", 100D);
    ravager.setTarget(bench.player);

    bench.kit.hit(bench.player, ravager, 1D, false);
    bench.advance(5);

    assertThat(ravager.damageTaken()).isZero();
  }

  @Test
  void theSameCreatureIsBittenOnceEveryTwentySeconds() {
    learn(1);
    StealthPairMob ravager = mob("ravager", 100D);
    List<AdaptEffectEvent> bites = StealthCueLog.cues(bench, "headsmans_hew");
    bench.kit.hit(bench.player, ravager, 1D, false);
    assertThat(bites).as("first").hasSize(1);

    clock.advance(19_000L);
    bench.kit.hit(bench.player, ravager, 1D, false);
    assertThat(bites).as("inside the window").hasSize(1);

    clock.advance(2_000L);
    PairTests.unseen(bench);
    bench.kit.hit(bench.player, ravager, 1D, false);
    assertThat(bites).as("after the window").hasSize(2);
  }

  @Test
  void aCreatureDeathMarkExecutesIsNotBitten() {
    learn(1);
    StealthPairMob weak = mob("pillager", 20D);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "headsmans_hew");

    bench.kit.hit(bench.player, weak, 1D, false);
    bench.advance(5);

    assertThat(cues).isEmpty();
  }

  @Test
  void withoutAnAxeInHandNothingHappens() {
    learn(1);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("stick")));
    StealthPairMob ravager = mob("ravager", 100D);

    bench.kit.hit(bench.player, ravager, 1D, false);
    bench.advance(5);

    assertThat(ravager.damageTaken()).isZero();
  }

  @Test
  void theBiteSendsItsCue() {
    learn(1);
    StealthPairMob ravager = mob("ravager", 100D);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "headsmans_hew");

    bench.kit.hit(bench.player, ravager, 1D, false);
    bench.advance(5);

    assertThat(cues).hasSize(1);
  }

  private static final class Clock implements AdaptClock {
    private long millis = System.currentTimeMillis();

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
