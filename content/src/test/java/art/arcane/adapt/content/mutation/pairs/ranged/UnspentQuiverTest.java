package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Chronos, second ability: Unspent Quiver refunds the arrows of a rewound window. */
class UnspentQuiverTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillChronos.class));
    archery = new Archery(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRewindReturnsHalfTheArrowsOfTheRewoundWindowAtTheFirstLevel() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 1);
    bench.upgrade("chronos", SecondChance.class, 1);
    archery.loose().remove();
    bench.advance(220);
    for (int i = 0; i < 4; i++) {
      archery.loose().remove();
    }

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(2);
  }

  @Test
  void theTopLevelReturnsEveryArrow() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    archery.loose().remove();
    archery.loose().remove();
    archery.loose().remove();

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(3);
  }

  @Test
  void arrowsStillLyingInTheWorldAreNotRefunded() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    archery.loose();
    archery.loose();
    archery.loose().remove();

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);
  }

  @Test
  void aPluginTeleportThatIsNoRewindReturnsNothing() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", SecondChance.class, 1);
    archery.loose().remove();
    archery.loose().remove();

    teleport();

    assertThat(bench.count(ArrowShots.ARROW)).isZero();
  }

  @Test
  void withoutSecondChanceNothingReturns() {
    bench.ability("ranged", "chronos", AbilitySlot.SECOND, 3);
    archery.loose().remove();
    archery.loose().remove();

    rewind();

    assertThat(bench.count(ArrowShots.ARROW)).isZero();
  }

  private void rewind() {
    var origin = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, origin, origin));
    bench.player.moveTo(origin.add(5D, 0D, 0D));
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 500D,
        FinalDamage.IDENTITY));
    bench.advance(2);
  }

  private void teleport() {
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), bench.player.location().add(5D, 0D, 0D),
        TeleportCause.PLUGIN));
  }
}
