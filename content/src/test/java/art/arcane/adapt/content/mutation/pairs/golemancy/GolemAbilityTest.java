package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

/** The bench and golem rig every Golemancy ability test starts from, for one partner skill. */
abstract class GolemAbilityTest {
  @TempDir
  Path data;

  SignatureBench bench;
  GolemRig rig;

  abstract Class<? extends SimpleSkill<?>> partnerSkill();

  abstract String partner();

  abstract AbilitySlot slot();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillGolemancy.class, partnerSkill()));
    rig = new GolemRig(bench);
  }

  @AfterEach
  void stop() {
    rig.close();
    bench.close();
  }

  /** Mutates the pair and learns this test's ability at {@code level}. */
  void learn(int level) {
    bench.ability("golemancy", partner(), slot(), level);
  }

  /** Mutates the pair without learning this test's ability. */
  void mutateOnly() {
    bench.kit.mutate("golemancy", partner());
  }

  <S extends Signature<?>> S handler(Class<S> type) {
    return bench.handler("golemancy", partner(), slot(), type);
  }

  /** A hostile mob of {@code type} with 20 health at ({@code x}, Y, {@code z}). */
  FakeLiving mob(String type, double x, double z) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    bench.world.add(mob);
    mob.setHealth(20D);
    bench.platform.host().track(mob);
    return mob;
  }

  FakeLiving armoured(String type, double x, double z, double armor) {
    FakeLiving mob = mob(type, x, z);
    mob.setAttributeBase(Attributes.ARMOR, armor);
    return mob;
  }
}
