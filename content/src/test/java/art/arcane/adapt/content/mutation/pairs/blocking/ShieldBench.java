package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestPlatform;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A {@link SignatureBench} for Blocking leading {@code partner}, with the shield moves the Blocking originals read. Hits
 * go through {@link BridgedPost}, a fresh copy per priority as on a live server.
 */
final class ShieldBench {
  final SignatureBench bench;
  final String partner;

  ShieldBench(Path data, String partner, Class<? extends SimpleSkill<?>> partnerSkill) {
    bench = new SignatureBench(data, List.of(SkillBlocking.class, partnerSkill));
    this.partner = partner;
  }

  ShieldBench(Path data, String partner, Class<? extends SimpleSkill<?>> partnerSkill, Class<? extends SimpleSkill<?>> extraSkill) {
    bench = new SignatureBench(data, List.of(SkillBlocking.class, partnerSkill, extraSkill));
    this.partner = partner;
  }

  /** A bench on {@code platform}, for tests that need to see what viewers are sent. */
  ShieldBench(TestPlatform platform, String partner, Class<? extends SimpleSkill<?>> partnerSkill) {
    bench = new SignatureBench(platform, List.of(SkillBlocking.class, partnerSkill));
    this.partner = partner;
  }

  void close() {
    ShieldAbility.Guard.forget(bench.player.uuid());
    bench.close();
  }

  /** Mutates Blocking with the partner and learns the ability in {@code slot} at {@code level}. */
  <S extends Signature<?>> S ability(AbilitySlot slot, int level, Class<S> type) {
    bench.ability("blocking", partner, slot, level);
    return bench.handler("blocking", partner, slot, type);
  }

  /** Learns the original or upgrade of {@code type} in {@code skill} at {@code level}. */
  <A extends Adaptation<?>> A learn(String skill, Class<A> type, int level) {
    List<Adaptation<?>> all = new ArrayList<>(bench.registry.getSkill(skill).getAdaptations());
    A adaptation = all.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  FakeLiving zombie(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  /** A shield in the off hand. */
  void shield() {
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  /** Right-clicks with the shield, which starts Perfect Guard's window. */
  void raise() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.OFF_HAND,
        bench.player.inventory().offHand(), bench.world.blockAt(0, SignatureBench.Y - 1, 1), BlockFace.UP,
        new Vec3(0.5D, SignatureBench.Y, 1.5D),
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** The attacker hits the player with a melee hit; the shield takes it all while the player blocks. */
  EntityDamageByEntityEvent struck(LivingRef attacker, double damage) {
    BlockedDamage blocked = bench.player.isBlocking() ? base -> base : BlockedDamage.NONE;
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, blocked));
  }

  /** Gives the player counter stacks, as blocked hits build them. */
  void stacks(int stacks) {
    ShieldAbility.Guard.add(bench.player, stacks, stacks);
  }

  /** Raises the shield and blocks a hit from the attacker. */
  EntityDamageByEntityEvent blocked(LivingRef attacker, double damage) {
    shield();
    bench.player.setBlocking(true);
    return struck(attacker, damage);
  }

  /** Raises the shield and takes one melee hit from the attacker inside the parry window. */
  EntityDamageByEntityEvent parry(LivingRef attacker) {
    shield();
    bench.player.setBlocking(true);
    raise();
    return struck(attacker, 6D);
  }

  /**
   * Raises the shield and takes one melee hit {@code afterMillis} later, before the shield blocks: vanilla shields
   * on 26.x start blocking five ticks after the raise.
   */
  EntityDamageByEntityEvent unblocked(LivingRef attacker, long afterMillis) throws InterruptedException {
    shield();
    bench.player.setBlocking(false);
    raise();
    Thread.sleep(afterMillis);
    return struck(attacker, 6D);
  }

  /** Another player two blocks away at a fifth of their health, low enough for Interpose to cover. */
  FakePlayer woundedAlly() {
    FakePlayer ally = bench.platform.player("Ally", 2.5D, SignatureBench.Y, 0.5D);
    ally.setHealth(ally.maxHealth() * 0.2D);
    return ally;
  }

  /** Sneak-blocks with a shield, ready to cover a nearby ally. */
  void guard() {
    shield();
    bench.player.setSneaking(true);
    bench.player.setBlocking(true);
  }

  /** The attacker hits the ally with a melee hit. */
  EntityDamageByEntityEvent hitAlly(FakePlayer ally, LivingRef attacker, double damage) {
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(ally, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** Learns Bulwark Bash and lands a sprinting, sneaking, falling shield crit on the target. */
  EntityDamageByEntityEvent bash(FakeLiving target, double damage) {
    learn("blocking", BlockingBulwarkBash.class, 5);
    shield();
    bench.player.setSneaking(true);
    bench.player.setSprinting(true);
    bench.player.setOnGround(false);
    bench.player.setFallDistance(1F);
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, true, FinalDamage.IDENTITY));
  }
}
