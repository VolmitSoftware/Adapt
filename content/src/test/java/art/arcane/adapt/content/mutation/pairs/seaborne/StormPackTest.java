package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Taming, second ability: Storm Pack calls lightning on your pets' bites in rain. */
class StormPackTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theTopLevelStrikesEveryBiteInRain() {
    sea.ability(AbilitySlot.SECOND, 3, StormPack.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.rain();

    assertThat(bites(2)).isEqualTo(2);
  }

  @Test
  void theFirstLevelNeedsThreeBitesInRain() {
    sea.ability(AbilitySlot.SECOND, 1, StormPack.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.rain();

    assertThat(bites(2)).isZero();
  }

  @Test
  void dryBitesStrikeEverySecondTimeAtFullRank() {
    sea.ability(AbilitySlot.SECOND, 3, StormPack.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    assertThat(bites(4)).isEqualTo(2);
  }

  private int bites(int count) {
    SeaMob wolf = sea.bench.world.add(new SeaMob(Id.minecraft("wolf"), new Loc(sea.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    wolf.setTameOwner(sea.bench.player.uuid());
    FakeLiving zombie = sea.zombie(3D);
    for (int bite = 0; bite < count; bite++) {
      sea.bench.adapt.post(new EntityDamageByEntityEvent(zombie, wolf, wolf, DamageCause.ENTITY_ATTACK,
          Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    }
    return sea.bench.world.lightningStrikes().size();
  }
}
