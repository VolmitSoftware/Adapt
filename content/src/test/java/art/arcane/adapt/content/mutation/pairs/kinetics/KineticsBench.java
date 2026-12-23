package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.adaptation.kinetics.KineticsQuakeGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;
import org.mockito.MockedStatic;

import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** A Signature bench for one Kinetics pair, with the steps the Kinetics ability tests repeat. */
final class KineticsBench {
  final SignatureBench bench;
  private final String partner;

  KineticsBench(Path data, String partner, Class<? extends SimpleSkill<?>> partnerSkill) {
    this.partner = partner;
    bench = new SignatureBench(data, List.of(SkillKinetics.class, partnerSkill));
  }

  void close() {
    bench.close();
  }

  /** Learns the ability in {@code slot} at {@code level} and checks its handler is a {@code type}. */
  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    bench.ability("kinetics", partner, slot, level);
    return bench.handler("kinetics", partner, slot, type);
  }

  FakeLiving zombie(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  void ground(String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(type));
  }

  void holdMace() {
    bench.player.holding(FakeItem.tool("mace", 500));
  }

  void holdSpear() {
    bench.player.holding(FakeItem.tool("iron_spear", 250));
  }

  /** Extra entity reach on the player, as a reach ability grants it. */
  void addReach(double blocks) {
    AdaptAttributeService.get().apply(bench.player, "adapt:kinetics/test_reach", "reach",
        Attributes.ENTITY_INTERACTION_RANGE, blocks, AttributeOperation.ADD_VALUE);
  }

  MockedStatic<AdaptApi> bukkit() {
    AdaptPlatform real = AdaptApi.platform();
    PlatformHost host = mock(PlatformHost.class, delegatesTo(real.host()));
    doReturn(PlatformFamily.BUKKIT).when(host).family();
    AdaptPlatform platform = new AdaptPlatform(host, real.scheduler(), real.fx(), real.viewers(), real.menus(),
        real.permissions(), real.protection(), real.recipes());
    MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::platform).thenReturn(platform);
    return api;
  }

  EntityDamageByEntityEvent damage(FakeLiving target, String type, double amount) {
    return new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft(type), amount, false, FinalDamage.IDENTITY);
  }

  EntityAttemptSmashAttackEvent smash(FakeLiving target, float fall) {
    bench.player.setFallDistance(fall);
    EntityAttemptSmashAttackEvent e = bench.adapt.post(new EntityAttemptSmashAttackEvent(bench.player, target,
        bench.player.inventory().mainHand(), true, UseResult.DEFAULT));
    bench.advance(2);
    return e;
  }

  EntityLungeEvent lunge() {
    EntityLungeEvent e = bench.adapt.post(new EntityLungeEvent(bench.player, 1));
    bench.advance(2);
    return e;
  }

  /** Puts Heavy Frame's planted stance on the player, as sneaking with a mace or spear would. */
  void brace() {
    bench.player.setSneaking(true);
    if (!KineticsKit.holdsMaceOrSpear(bench.player)) {
      holdMace();
    }
    AdaptAttributeService.get().apply(bench.player, KineticsHeavyFrame.ID.toString(), "plant-kb",
        Attributes.KNOCKBACK_RESISTANCE, 0.5D, AttributeOperation.ADD_VALUE);
  }

  /** Puts Quake Guard's brace on the player, as a smash would. */
  void quakeBrace() {
    AdaptAttributeService.get().apply(bench.player, KineticsQuakeGuard.ID.toString(), "quake-kb",
        Attributes.KNOCKBACK_RESISTANCE, 0.5D, AttributeOperation.ADD_VALUE);
  }
}
