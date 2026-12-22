package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Enchanting, second ability: Orb Rift brings the experience orbs where you left. */
class OrbRiftTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void orbsNearYourTakeOffComeAlongAPearl() {
    bench.ability("rift", "enchanting", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "enchanting", AbilitySlot.SECOND, OrbRift.class)).isNotNull();
    Orb near = orb(4.5D);
    Orb far = orb(10.5D);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(near.location().distance(bench.player.location())).isLessThan(1D);
    assertThat(far.location().x()).isEqualTo(10.5D);
  }

  @Test
  void theTopLevelReachesFartherOnABlink() {
    bench.ability("rift", "enchanting", AbilitySlot.SECOND, 3);
    Orb far = orb(-11.5D);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(far.location().distance(bench.player.location())).isLessThan(1D);
  }

  @Test
  void withoutTheAbilityOrbsStay() {
    bench.kit.mutate("rift", "enchanting");
    Orb near = orb(2.5D);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(near.location().x()).isEqualTo(2.5D);
  }

  private Orb orb(double x) {
    return bench.world.add(new Orb(new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
  }

  private static final class Orb extends FakeEntity implements ExperienceOrbRef {
    private int experience = 5;
    private int count = 1;

    private Orb(Loc at) {
      super(Id.minecraft("experience_orb"), at);
    }

    @Override
    public int experience() {
      return experience;
    }

    @Override
    public void setExperience(int experience) {
      this.experience = experience;
    }

    @Override
    public int count() {
      return count;
    }

    @Override
    public void setCount(int count) {
      this.count = count;
    }
  }
}
