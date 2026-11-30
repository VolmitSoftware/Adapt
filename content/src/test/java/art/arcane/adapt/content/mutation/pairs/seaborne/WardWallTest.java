package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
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
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Seaborne leading Golemancy, third ability: Ward Wall feeds Tidal Ward when your golem takes a hit. */
class WardWallTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aHitOnYourGolemBesideYouAddsWard() {
    sea.ability(AbilitySlot.THIRD, 1, WardWall.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.inWater(false);
    SeaMob golem = golem();

    try (MockedStatic<GolemancyRuntime> runtime = owned(golem)) {
      hit(golem);
    }

    assertThat(SeaborneKit.ward().held(sea.bench.player)).isEqualTo(2D);
  }

  @Test
  void aStrangersGolemAddsNothing() {
    sea.ability(AbilitySlot.THIRD, 3, WardWall.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.inWater(false);

    hit(golem());

    assertThat(SeaborneKit.ward().held(sea.bench.player)).isZero();
  }

  private SeaMob golem() {
    return sea.bench.world.add(new SeaMob(Id.minecraft("iron_golem"), new Loc(sea.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
  }

  private void hit(SeaMob golem) {
    FakeLiving zombie = sea.zombie(3D);
    sea.bench.adapt.post(new EntityDamageByEntityEvent(golem, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
  }

  private MockedStatic<GolemancyRuntime> owned(SeaMob golem) {
    return SeaGolems.bind(golem, sea.bench.player, GolemBody.IRON, GolemCoreType.GUARDIAN);
  }
}
