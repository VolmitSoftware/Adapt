package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Ranged, third ability: pet kills charge piercing arrows. */
class PackVolleyTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRanged.class, "ranged", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void theChargesShowOnTheHudAndClearWithTheLastArrow() {
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    try {
      link.grant(pets.player.uuid(), ClientProtocol.HUD);
      pets.learn(1);
      pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

      assertThat(link.frames()).filteredOn((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus).last()
          .isInstanceOfSatisfying(ServerFrame.HudStatus.class, (ServerFrame.HudStatus status) -> {
            assertThat(status.glyph()).isEqualTo(HudGlyph.CHARGES);
            assertThat(status.stacks()).isEqualTo(2);
          });
      shoot();
      shoot();
      assertThat(link.frames()).last().isInstanceOf(ServerFrame.HudClear.class);
    } finally {
      ClientHud.uninstall();
    }
  }

  @Test
  void aPetsKillMakesTheNextTwoArrowsPierceOneMore() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), wolf);

    FakeProjectile first = shoot();
    FakeProjectile second = shoot();

    assertThat(first.pierceLevel()).isEqualTo(1);
    assertThat(second.pierceLevel()).isEqualTo(1);
    assertThat(shoot().pierceLevel()).isZero();
  }

  @Test
  void theTopLevelChargesSixArrows() {
    pets.learn(3);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(pets.handler(PackVolley.class).charges(pets.player)).isEqualTo(6);
  }

  @Test
  void withoutTheAbilityArrowsStayPlain() {
    pets.mutateOnly();
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(shoot().pierceLevel()).isZero();
  }

  private FakeProjectile shoot() {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 0.5D, 62D, 0.5D)));
    arrow.setShooter(pets.player);
    pets.bench.adapt.post(new ProjectileLaunchEvent(arrow));
    return arrow;
  }
}
