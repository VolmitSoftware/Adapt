package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Herbalism, first ability: every melee hit your raised shield blocks releases a bee from the shield
 * that swarms the attacker, up to a few alive at once. A bee stings a few times and flies off; bees alive when something
 * else hits you turn on it. Wild bees nearby still join in.
 */
public final class HiveGuard extends ShieldAbility<HiveGuard.Config> {
  private static final ParticleSpec NECTAR = ParticleSpec.of(Id.minecraft("falling_nectar"));
  private static final Id BUZZ = Id.minecraft("entity.bee.loop_aggressive");
  private final Map<UUID, Set<MobRef>> swarms = playerState();

  public HiveGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"), Hook.BLOCK);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxAliveByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().stings, 0), 2);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || TargetRules.claimed(attacker)
        || !TargetRules.harmable(this, p, attacker) || Mutations.farmed(p, attacker)) {
      return Outcome.MISSED;
    }
    Set<MobRef> swarm = swarm(p);
    if (swarm.size() >= byLevel(getConfig().maxAliveByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<MobRef> conjured = SummonedBees.muster(p, shieldBlock(p), 0D, 1, getConfig().lifeTicks);
    if (conjured.isEmpty()) {
      return Outcome.MISSED;
    }
    swarm.addAll(conjured);
    List<MobRef> sent = new ArrayList<>(conjured);
    int wild = byLevel(getConfig().wildBeesByLevel, use.level());
    sent.addAll(SummonedBees.muster(p, null, getConfig().beeRadius, wild, getConfig().lifeTicks));
    SummonedBees.sic(sent, attacker, getConfig().stings);
    burst(p, attacker);
    return Outcome.INSTANT;
  }

  /** The bees of this player that are still alive, dropping the ones that left. */
  private Set<MobRef> swarm(PlayerRef p) {
    Set<MobRef> swarm = swarms.computeIfAbsent(p.uuid(), (UUID ignored) -> ConcurrentHashMap.newKeySet());
    swarm.removeIf((MobRef bee) -> !bee.isValid() || bee.isDead());
    return swarm;
  }

  /** The block at the shield, where a released bee appears. */
  private static BlockRef shieldBlock(PlayerRef p) {
    Loc eye = p.eyeLocation();
    return p.world().blockAt(eye.blockX(), eye.blockY(), eye.blockZ());
  }

  private void burst(PlayerRef p, LivingRef attacker) {
    int flight = getConfig().burstTicks;
    Vec3 shield = GuardFx.shieldOffset(p);
    GuardFx.cue(this, (EntityRef) p, BlockingDeclarations.CUE_HIVE_GUARD, FxArgs.builder().entity("target", attacker.uuid())
            .integer("ticks", flight).build(), FxPriority.COMBAT, p, (FxEmitter emitter) -> emitter
        .particle(NECTAR, 3, shield.x(), shield.y(), shield.z(), 0.1D, 0D)
        .sound(BUZZ, 0.5F, 1.2F));
    Vec3 hit = attacker.location().position().subtract(p.location().position()).add(0D, attacker.height() * 0.55D, 0D);
    GuardFx.packFlight(this, p.location(), p, PackLook.STREAK, SkillMaterial.HERBALISM_POLLEN, 0.3D,
        GuardFx.facing(hit.withY(0)), flight, (PlayerRef viewer) -> true, shield, hit);
  }

  /**
   * A sting of one of this player's bees is heard and seen where it lands; anything else that hits the player and has
   * no bee on it yet gets one of the swarm sent after it.
   */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing()) {
      return;
    }
    if (e.damager() instanceof MobRef bee && e.entity() instanceof LivingRef victim) {
      PlayerRef owner = ownerOf(bee);
      if (owner != null) {
        fx(victim.location().add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
            .particle(NECTAR, 2, 0D, 0D, 0D, 0.15D, 0D)
            .sound(Sounds.ENTITY_BEE_STING, 0.7F, 1F);
        return;
      }
    }
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || getActiveLevel(p) <= 0) {
      return;
    }
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (attacker != null && !(e.damager() instanceof ProjectileRef)) {
      AdaptApi.scheduler().runEntity(p, () -> turnOn(p, attacker), 1);
    }
  }

  private @Nullable PlayerRef ownerOf(MobRef bee) {
    for (Map.Entry<UUID, Set<MobRef>> entry : swarms.entrySet()) {
      if (entry.getValue().contains(bee)) {
        return AdaptApi.platform().host().player(entry.getKey());
      }
    }
    return null;
  }

  /** Sends one living bee after {@code attacker} unless a bee is already on it. */
  private void turnOn(PlayerRef p, LivingRef attacker) {
    if (!attacker.isValid() || attacker.isDead() || TargetRules.claimed(attacker) || !TargetRules.harmable(this, p, attacker)
        || Mutations.farmed(p, attacker) || getActiveLevel(p) <= 0) {
      return;
    }
    MobRef pick = null;
    for (MobRef bee : swarm(p)) {
      LivingRef on = bee.target();
      if (on != null && on.uuid().equals(attacker.uuid())) {
        return;
      }
      if (pick == null || (on == null && pick.target() != null)) {
        pick = bee;
      }
    }
    if (pick != null) {
      SummonedBees.sic(List.of(pick), attacker, getConfig().stings);
    }
  }

  @ConfigDescription("Every melee hit your raised shield blocks releases a bee that swarms the attacker, stinging and poisoning it before it flies off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most of your bees alive at once at levels 1, 2 and 3.", impact = "Higher values keep a bigger swarm on your attackers.")
    int[] maxAliveByLevel = {3, 4, 6};
    @ConfigDoc(value = "Times one bee stings before it flies off.", impact = "Higher values keep each bee on its target longer.")
    int stings = 3;
    @ConfigDoc(value = "Ticks a bee lives before it vanishes.", impact = "Higher values let bees wait longer for a target.")
    int lifeTicks = 300;
    @ConfigDoc(value = "Wild bees that join each release at levels 1, 2 and 3.", impact = "Higher values call more wild bees to the fight.")
    int[] wildBeesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around you wild bees answer from.", impact = "Higher values call bees from farther away.")
    double beeRadius = 16D;
    @ConfigDoc(value = "Ticks the shield's burst takes to reach the attacker on screen.", impact = "Lower values show the release faster.")
    int burstTicks = 10;
  }
}
