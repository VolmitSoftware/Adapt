package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Chronos, third ability: Clean Hour banks time in the bottle on clean kills. */
class CleanHourTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "chronos", SkillChronos.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("chronos", TimeLord.class, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.player.inventory().setItem(0, ChronoTimeBottle.withStoredSeconds(0D));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aCleanKillBanksTwoSeconds() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.zombie(0.5D, 2.5D));

    assertThat(stored()).isEqualTo(2D);
  }

  @Test
  void bigGameAtTheTopLevelBanksEleven() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER));

    assertThat(stored()).isEqualTo(11D);
  }

  @Test
  void anUncleanKillBanksNothing() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    hunter.kill(hunter.zombie(0.5D, 2.5D));

    assertThat(stored()).isZero();
  }

  private double stored() {
    ItemRef bottle = hunter.bench.player.inventory().item(0);
    return ChronoTimeBottle.getStoredSeconds(bottle);
  }
}
