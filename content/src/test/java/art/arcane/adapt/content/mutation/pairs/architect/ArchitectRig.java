package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A bench for the abilities Architect leads: the architect skill, one partner, and the moves they all share. */
final class ArchitectRig {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  final SignatureBench bench;
  private final String partner;

  /** A rig on Architect, {@code partnerSkill} and {@code others}, for abilities that meet another skill's adaptation. */
  @SafeVarargs
  ArchitectRig(Path data, String partner, Class<? extends SimpleSkill<?>> partnerSkill, Class<? extends SimpleSkill<?>>... others) {
    List<Class<? extends SimpleSkill<?>>> skills = new ArrayList<>(List.of(SkillArchitect.class, partnerSkill));
    skills.addAll(List.of(others));
    this.bench = new SignatureBench(data, skills);
    this.partner = partner;
  }

  void close() {
    bench.close();
  }

  /** Learns the ability in {@code slot} at {@code level} and checks its class. */
  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    bench.ability("architect", partner, slot, level);
    return bench.handler("architect", partner, slot, type);
  }

  /** Sets the ordinary adaptation {@code type} of {@code skill} to {@code level}. */
  <A extends Adaptation<?>> A adaptation(String skill, Class<A> type, int level) {
    Skill<?> line = bench.registry.getSkill(skill);
    for (Adaptation<?> adaptation : line.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError(type.getSimpleName() + " is not registered in " + skill);
  }

  /** Puts {@code type} at the spot and posts its place event from the bench player holding it. */
  BlockRef place(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    BlockRef block = bench.world.blockAt(x, y, z);
    FakeItem item = FakeItem.of(type);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN), item, Hand.MAIN_HAND));
    return block;
  }

  BlockRef block(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    return bench.world.blockAt(x, y, z);
  }

  /** A hostile that reports damage the bench player deals it, as a server does. */
  FakeLiving zombie(double x, double y, double z) {
    ArchitectBrickbat brickbat = adaptationOf("architect", ArchitectBrickbat.class);
    AbilityHitLiving zombie = new AbilityHitLiving(bench.adapt, brickbat, Id.minecraft("zombie"), new Loc(bench.world, x, y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    bench.world.add(zombie);
    bench.platform.host().track(zombie);
    return zombie;
  }

  /** Learns Brickbat at {@code level} and holds {@code amount} of {@code block}. */
  void brickbat(int level, String block, int amount) {
    adaptation("architect", ArchitectBrickbat.class, level);
    FakeItem item = FakeItem.of(block);
    item.setAmount(amount);
    bench.player.holding(item);
  }

  /** Punches {@code target}, which Brickbat turns into a throw, and lands the thrown block on it. */
  void throwAt(FakeLiving target) {
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    for (ProjectileRef ball : balls()) {
      bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
    }
    bench.advance(20);
  }

  /** Punches {@code target} to throw, then lands the block on the ground instead. */
  void throwAtGround(FakeLiving target) {
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    for (ProjectileRef ball : balls()) {
      bench.adapt.post(new ProjectileHitEvent(ball, null, null, null));
    }
    bench.advance(20);
  }

  List<ProjectileRef> balls() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }

  <A extends Adaptation<?>> A adaptationOf(String skill, Class<A> type) {
    for (Adaptation<?> adaptation : bench.registry.getSkill(skill).getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new AssertionError(type.getSimpleName() + " is not registered in " + skill);
  }

  void heard() {
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }
}
