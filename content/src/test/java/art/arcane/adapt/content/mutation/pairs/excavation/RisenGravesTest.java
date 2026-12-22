package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RisenGravesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillTragOul.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private RisenGraves learn(int level) {
    Ground.setUp(bench, "tragoul", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "tragoul", AbilitySlot.FIRST, RisenGraves.class) : null;
  }

  private int found(String type) {
    return bench.count(Id.minecraft(type));
  }

  private List<EntityRef> spawned(String type) {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity.type().equals(Id.minecraft(type)) && entity.isValid()) {
        found.add(entity);
      }
    }
    return found;
  }

  private art.arcane.adapt.platform.event.entity.EntityDeathEvent death(FakeLiving victim, EntityRef by,
                                                                    art.arcane.adapt.platform.entity.PlayerRef killer) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDeathEvent(victim, killer, by, by,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  @Test
  void aGraveRisesOnYourSideAndCrumblesLater() {
    learn(1).getConfig().graveChance = 1D;

    Ground.dig(bench, 0, 60, 3, "dirt");
    List<EntityRef> dead = new ArrayList<>(spawned("zombie"));
    dead.addAll(spawned("skeleton"));
    EntityRef servant = dead.get(0);
    art.arcane.adapt.platform.event.entity.EntityTargetEvent turn = bench.adapt.post(
        new art.arcane.adapt.platform.event.entity.EntityTargetEvent(servant, bench.player,
            art.arcane.adapt.platform.event.entity.EntityTargetEvent.Reason.CLOSEST_PLAYER));
    bench.advance(RisenGraves.CLIMB_TICKS + 1200 + RisenGraves.SINK_TICKS + 1);

    assertThat(dead).hasSize(1);
    assertThat(turn.isCancelled()).isTrue();
    assertThat(servant.isValid()).isFalse();
  }

  @Test
  void theServantClimbsOutOfTheGroundUnhurtAndQuiet() {
    learn(1).getConfig().graveChance = 1D;

    Ground.dig(bench, 0, 60, 3, "dirt");
    EntityRef servant = servant();

    assertThat(servant.location().y()).isCloseTo(59D, within(1.0E-6D));
    assertThat(servant.isInvulnerable()).isTrue();
    assertThat(servant.isSilent()).isTrue();
    assertThat(servant.hasGravity()).isFalse();
    bench.advance(RisenGraves.CLIMB_TICKS - 1);
    assertThat(servant.location().y()).isLessThan(60D);
    assertThat(servant.isInvulnerable()).isTrue();
    bench.advance(1);
    assertThat(servant.location().y()).isCloseTo(60D, within(1.0E-6D));
    assertThat(servant.isInvulnerable()).isFalse();
    assertThat(servant.isSilent()).isFalse();
    assertThat(servant.hasGravity()).isTrue();
  }

  @Test
  void theServantSinksBackUnhurtBeforeItIsGone() {
    learn(1).getConfig().graveChance = 1D;

    Ground.dig(bench, 0, 60, 3, "dirt");
    EntityRef servant = servant();
    bench.advance(RisenGraves.CLIMB_TICKS + 1200);
    double top = servant.location().y();

    assertThat(servant.isValid()).isTrue();
    assertThat(servant.isInvulnerable()).isTrue();
    assertThat(servant.isSilent()).isTrue();
    bench.advance(RisenGraves.SINK_TICKS - 1);
    assertThat(servant.isValid()).isTrue();
    assertThat(servant.isInvulnerable()).isTrue();
    assertThat(servant.location().y()).isLessThan(top);
    bench.advance(1);
    assertThat(servant.isValid()).isFalse();
  }

  @Test
  void theCrustIsBloodiedFlintNotGreen() {
    assertThat(RisenGraves.CRUST.packed()).isNotEqualTo(0x5ADC8C);
    assertThat(RisenGraves.mix(art.arcane.adapt.api.fx.SkillMaterial.TRAGOUL_BLOOD,
        art.arcane.adapt.api.fx.SkillMaterial.EXCAVATION_FLINT, 0D)).isEqualTo(art.arcane.adapt.api.fx.SkillMaterial.TRAGOUL_BLOOD);
    assertThat(RisenGraves.climbHeight(RisenGraves.CLIMB_TICKS)).isEqualTo(1D);
  }

  private EntityRef servant() {
    List<EntityRef> risen = new ArrayList<>(spawned("zombie"));
    risen.addAll(spawned("skeleton"));
    assertThat(risen).hasSize(1);
    return risen.get(0);
  }

  @Test
  void withoutTheAbilityNoGraveOpens() {
    learn(0);

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(spawned("zombie")).isEmpty();
    assertThat(spawned("skeleton")).isEmpty();
  }
}
